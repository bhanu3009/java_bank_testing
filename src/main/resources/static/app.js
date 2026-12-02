(() => {
    "use strict";

    const THEME_STORAGE_KEY = "oceanbank_theme";

    const inrFormatter = new Intl.NumberFormat("en-IN", {
        style: "currency",
        currency: "INR",
        minimumFractionDigits: 2,
        maximumFractionDigits: 2
    });

    const state = {
        account: null,
        transactions: [],
        activeFilter: "ALL",
        searchQuery: ""
    };

    const el = {
        authView: document.getElementById("auth-view"),
        dashboardView: document.getElementById("dashboard-view"),
        userNav: document.getElementById("user-nav"),
        navName: document.getElementById("nav-customer-name"),
        navUsername: document.getElementById("nav-customer-username"),
        logoutBtn: document.getElementById("logout-btn"),

        tabLogin: document.getElementById("tab-login"),
        tabRegister: document.getElementById("tab-register"),
        loginForm: document.getElementById("login-form"),
        registerForm: document.getElementById("register-form"),
        authAlert: document.getElementById("auth-alert"),

        dashName: document.getElementById("dash-name"),
        dashAccountNumber: document.getElementById("dash-account-number"),
        dashBalance: document.getElementById("dash-balance"),
        dashAlert: document.getElementById("dash-alert"),
        copyAccountBtn: document.getElementById("copy-account-btn"),
        refreshBtn: document.getElementById("refresh-btn"),

        depositForm: document.getElementById("deposit-form"),
        withdrawForm: document.getElementById("withdraw-form"),
        transferForm: document.getElementById("transfer-form"),

        txTbody: document.getElementById("tx-tbody"),
        historySearch: document.getElementById("history-search"),
        historyFilters: document.getElementById("history-filters")
    };

    // Theme management
    function applyTheme(theme) {
        const chosen = theme === "monochrome" ? "monochrome" : "ocean";
        document.documentElement.setAttribute("data-theme", chosen);
        localStorage.setItem(THEME_STORAGE_KEY, chosen);
        document.querySelectorAll("[data-theme-choice]").forEach((btn) => {
            btn.classList.toggle("active", btn.dataset.themeChoice === chosen);
        });
    }

    function initTheme() {
        const saved = localStorage.getItem(THEME_STORAGE_KEY) || "ocean";
        applyTheme(saved);
        document.querySelectorAll("[data-theme-choice]").forEach((btn) => {
            btn.addEventListener("click", () => applyTheme(btn.dataset.themeChoice));
        });
    }

    // Alerts
    function showAlert(target, message, type) {
        target.textContent = message;
        target.className = "alert " + (type === "error" ? "alert-error" : "alert-success");
    }

    function clearAlert(target) {
        target.textContent = "";
        target.className = "alert hidden";
    }

    // Formatting
    function formatInr(value) {
        const num = Number(value);
        if (Number.isNaN(num)) {
            return "₹0.00";
        }
        return inrFormatter.format(num);
    }

    function formatDate(isoString) {
        if (!isoString) {
            return "—";
        }
        const date = new Date(isoString);
        if (Number.isNaN(date.getTime())) {
            return String(isoString);
        }
        return date.toLocaleString("en-IN", {
            day: "2-digit",
            month: "short",
            year: "numeric",
            hour: "2-digit",
            minute: "2-digit"
        });
    }

    // API helper
    async function apiFetch(url, options = {}) {
        const response = await fetch(url, {
            credentials: "same-origin",
            headers: {
                "Content-Type": "application/json",
                ...(options.headers || {})
            },
            ...options
        });

        let payload = null;
        const text = await response.text();
        if (text) {
            try {
                payload = JSON.parse(text);
            } catch {
                payload = { error: text };
            }
        }

        if (!response.ok) {
            const error = new Error((payload && payload.error) || "Request failed");
            error.status = response.status;
            throw error;
        }
        return payload;
    }

    // View switching
    function renderSignedIn(account) {
        state.account = account;
        el.authView.classList.add("hidden");
        el.dashboardView.classList.remove("hidden");
        el.userNav.classList.remove("hidden");

        el.navName.textContent = account.name;
        el.navUsername.textContent = "@" + account.username;
        el.dashName.textContent = account.name;
        el.dashAccountNumber.textContent = account.accountNumber;
        el.dashBalance.textContent = formatInr(account.balance);
    }

    function renderSignedOut() {
        state.account = null;
        state.transactions = [];
        el.dashboardView.classList.add("hidden");
        el.userNav.classList.add("hidden");
        el.authView.classList.remove("hidden");

        el.depositForm.reset();
        el.withdrawForm.reset();
        el.transferForm.reset();
        clearAlert(el.dashAlert);
        renderTransactions();
    }

    // Transaction table rendering (safe DOM construction)
    function renderTransactions() {
        const tbody = el.txTbody;
        tbody.replaceChildren();

        const query = state.searchQuery.trim().toLowerCase();
        const filtered = state.transactions.filter((tx) => {
            if (state.activeFilter !== "ALL" && tx.type !== state.activeFilter) {
                return false;
            }
            if (!query) {
                return true;
            }
            const ref = (tx.referenceNumber || "").toLowerCase();
            const acct = (tx.counterpartyAccountNumber || "").toLowerCase();
            const desc = (tx.description || "").toLowerCase();
            const type = (tx.type || "").toLowerCase();
            return ref.includes(query) || acct.includes(query) || desc.includes(query) || type.includes(query);
        });

        if (filtered.length === 0) {
            const row = document.createElement("tr");
            const cell = document.createElement("td");
            cell.colSpan = 6;
            cell.className = "empty-state";
            cell.textContent = state.transactions.length === 0
                ? "No transactions recorded yet. Make a deposit to get started."
                : "No transactions match the current filter.";
            row.appendChild(cell);
            tbody.appendChild(row);
            return;
        }

        filtered.forEach((tx) => {
            const tr = document.createElement("tr");

            const tdDate = document.createElement("td");
            tdDate.textContent = formatDate(tx.date);

            const tdType = document.createElement("td");
            const badge = document.createElement("span");
            badge.className = "type-pill type-" + (tx.type || "").toLowerCase();
            badge.textContent = tx.type;
            tdType.appendChild(badge);

            const tdRef = document.createElement("td");
            const refCode = document.createElement("code");
            refCode.className = "ref-code";
            refCode.title = "Click to copy reference number";
            refCode.textContent = tx.referenceNumber;
            refCode.addEventListener("click", () => copyText(tx.referenceNumber, "Reference number copied"));
            tdRef.appendChild(refCode);

            const tdDetails = document.createElement("td");
            tdDetails.textContent = tx.description || (tx.counterpartyAccountNumber ? "Account " + tx.counterpartyAccountNumber : "—");

            const tdAmount = document.createElement("td");
            tdAmount.className = "align-right tx-amount";
            const isCredit = tx.type === "Deposit" || tx.type === "Received";
            tdAmount.textContent = (isCredit ? "+ " : "- ") + formatInr(tx.amount);

            const tdBalance = document.createElement("td");
            tdBalance.className = "align-right tx-balance";
            tdBalance.textContent = formatInr(tx.balanceAfter);

            tr.append(tdDate, tdType, tdRef, tdDetails, tdAmount, tdBalance);
            tbody.appendChild(tr);
        });
    }

    async function loadDashboardData() {
        const [account, transactions] = await Promise.all([
            apiFetch("/api/accounts/me"),
            apiFetch("/api/accounts/transactions")
        ]);
        renderSignedIn(account);
        state.transactions = transactions;
        renderTransactions();
    }

    async function copyText(value, feedbackMessage) {
        try {
            await navigator.clipboard.writeText(value);
            showAlert(el.dashAlert, feedbackMessage + ": " + value, "success");
        } catch {
            showAlert(el.dashAlert, "Copied: " + value, "success");
        }
    }

    // Event bindings
    function bindAuthTabs() {
        el.tabLogin.addEventListener("click", () => {
            el.tabLogin.classList.add("active");
            el.tabRegister.classList.remove("active");
            el.loginForm.classList.remove("hidden");
            el.registerForm.classList.add("hidden");
            clearAlert(el.authAlert);
        });

        el.tabRegister.addEventListener("click", () => {
            el.tabRegister.classList.add("active");
            el.tabLogin.classList.remove("active");
            el.registerForm.classList.remove("hidden");
            el.loginForm.classList.add("hidden");
            clearAlert(el.authAlert);
        });

        document.querySelectorAll(".toggle-pw").forEach((btn) => {
            btn.addEventListener("click", () => {
                const input = document.getElementById(btn.dataset.target);
                const showing = input.type === "text";
                input.type = showing ? "password" : "text";
                btn.textContent = showing ? "Show" : "Hide";
            });
        });
    }

    function bindAuthForms() {
        el.loginForm.addEventListener("submit", async (e) => {
            e.preventDefault();
            clearAlert(el.authAlert);
            const username = document.getElementById("login-username").value;
            const password = document.getElementById("login-password").value;

            try {
                const result = await apiFetch("/api/auth/login", {
                    method: "POST",
                    body: JSON.stringify({ username, password })
                });
                el.loginForm.reset();
                renderSignedIn(result.account);
                await loadDashboardData();
            } catch (err) {
                showAlert(el.authAlert, err.message, "error");
            }
        });

        el.registerForm.addEventListener("submit", async (e) => {
            e.preventDefault();
            clearAlert(el.authAlert);
            const name = document.getElementById("reg-name").value;
            const username = document.getElementById("reg-username").value;
            const password = document.getElementById("reg-password").value;

            try {
                const result = await apiFetch("/api/auth/register", {
                    method: "POST",
                    body: JSON.stringify({ name, username, password })
                });
                el.registerForm.reset();
                renderSignedIn(result.account);
                await loadDashboardData();
                showAlert(
                    el.dashAlert,
                    "Welcome! Your new account number is " + result.account.accountNumber + " (starting balance ₹0.00).",
                    "success"
                );
            } catch (err) {
                showAlert(el.authAlert, err.message, "error");
            }
        });

        el.logoutBtn.addEventListener("click", async () => {
            try {
                await apiFetch("/api/auth/logout", { method: "POST" });
            } finally {
                renderSignedOut();
            }
        });
    }

    function bindBankingForms() {
        document.querySelectorAll(".quick-chips .chip").forEach((chip) => {
            chip.addEventListener("click", () => {
                const targetId = chip.parentElement.dataset.target;
                const input = document.getElementById(targetId);
                input.value = chip.dataset.value;
                input.focus();
            });
        });

        el.copyAccountBtn.addEventListener("click", () => {
            if (state.account) {
                copyText(state.account.accountNumber, "Account number copied");
            }
        });

        el.refreshBtn.addEventListener("click", async () => {
            try {
                await loadDashboardData();
                showAlert(el.dashAlert, "Balance and ledger refreshed.", "success");
            } catch (err) {
                if (err.status === 401) {
                    renderSignedOut();
                } else {
                    showAlert(el.dashAlert, err.message, "error");
                }
            }
        });

        el.depositForm.addEventListener("submit", async (e) => {
            e.preventDefault();
            const amount = document.getElementById("deposit-amount").value;
            try {
                const res = await apiFetch("/api/accounts/deposit", {
                    method: "POST",
                    body: JSON.stringify({
                        amount: Number(amount),
                        accountNumber: state.account ? state.account.accountNumber : null
                    })
                });
                el.depositForm.reset();
                await loadDashboardData();
                showAlert(
                    el.dashAlert,
                    "Deposited " + formatInr(amount) + ". Reference: " + res.referenceNumber,
                    "success"
                );
            } catch (err) {
                if (err.status === 401) {
                    renderSignedOut();
                    return;
                }
                showAlert(el.dashAlert, err.message, "error");
            }
        });

        el.withdrawForm.addEventListener("submit", async (e) => {
            e.preventDefault();
            const amount = document.getElementById("withdraw-amount").value;
            try {
                const res = await apiFetch("/api/accounts/withdraw", {
                    method: "POST",
                    body: JSON.stringify({
                        amount: Number(amount),
                        accountNumber: state.account ? state.account.accountNumber : null
                    })
                });
                el.withdrawForm.reset();
                await loadDashboardData();
                showAlert(
                    el.dashAlert,
                    "Withdrew " + formatInr(amount) + ". Reference: " + res.referenceNumber,
                    "success"
                );
            } catch (err) {
                if (err.status === 401) {
                    renderSignedOut();
                    return;
                }
                showAlert(el.dashAlert, err.message, "error");
            }
        });

        el.transferForm.addEventListener("submit", async (e) => {
            e.preventDefault();
            const receiverAccountNumber = document.getElementById("transfer-receiver").value.trim();
            const amount = document.getElementById("transfer-amount").value;
            try {
                const res = await apiFetch("/api/accounts/transfer", {
                    method: "POST",
                    body: JSON.stringify({
                        receiverAccountNumber,
                        amount: Number(amount),
                        fromAccountNumber: state.account ? state.account.accountNumber : null
                    })
                });
                el.transferForm.reset();
                await loadDashboardData();
                showAlert(
                    el.dashAlert,
                    "Sent " + formatInr(amount) + " to " + receiverAccountNumber + ". Reference: " + res.referenceNumber,
                    "success"
                );
            } catch (err) {
                if (err.status === 401) {
                    renderSignedOut();
                    return;
                }
                showAlert(el.dashAlert, err.message, "error");
            }
        });

        el.historySearch.addEventListener("input", (e) => {
            state.searchQuery = e.target.value || "";
            renderTransactions();
        });

        el.historyFilters.querySelectorAll(".pill").forEach((pill) => {
            pill.addEventListener("click", () => {
                el.historyFilters.querySelectorAll(".pill").forEach((p) => p.classList.remove("active"));
                pill.classList.add("active");
                state.activeFilter = pill.dataset.filter;
                renderTransactions();
            });
        });
    }

    async function bootstrap() {
        initTheme();
        bindAuthTabs();
        bindAuthForms();
        bindBankingForms();

        try {
            const account = await apiFetch("/api/auth/me");
            renderSignedIn(account);
            await loadDashboardData();
        } catch {
            renderSignedOut();
        }
    }

    bootstrap();
})();
