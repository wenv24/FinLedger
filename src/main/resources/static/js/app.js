const $ = (selector, root = document) => root.querySelector(selector);
const $$ = (selector, root = document) => Array.from(root.querySelectorAll(selector));

const TOKEN_KEY = "finledger.token";
const USER_KEY = "finledger.user";
const PAGE_SIZE = 8;
const CURRENCY_SYMBOLS = { CNY: "¥", USD: "$", HKD: "HK$" };
const CURRENCY_LABELS = { CNY: "人民币", USD: "美元", HKD: "港币" };
const TYPE_LABELS = { DEPOSIT: "存入", WITHDRAW: "取出", TRANSFER: "转账" };
const STATUS_LABELS = { ACTIVE: "正常", FROZEN: "已冻结", CLOSED: "已销户" };

const state = {
  token: localStorage.getItem(TOKEN_KEY) || "",
  user: readStoredUser(),
  accounts: [],
  selectedAccount: null,
  transactions: [],
  totalElements: 0,
  page: 0,
  filterType: "ALL",
  pendingTransfer: null,
  toastTimer: null
};

function readStoredUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || "null");
  } catch (error) {
    return null;
  }
}

function init() {
  bindEvents();
  loadLoginMode();
  if (state.token && state.user) {
    showDashboard();
    renderUser();
    loadAccounts();
  } else {
    showAuth();
  }
}

async function loadLoginMode() {
  try {
    const response = await fetch("/api/auth/mode");
    if (!response.ok) {
      return;
    }
    const { demoLoginEnabled } = await response.json();
    const account = $("#loginEmail");
    const label = $("#loginAccountLabel");
    const note = $("#loginModeNote");
    const password = $("#loginPassword");
    if (!account || !label || !note || !password) {
      return;
    }
    if (demoLoginEnabled) {
      account.type = "text";
      account.placeholder = "任意账号都可以";
      account.autocomplete = "username";
      label.textContent = "账号";
      password.placeholder = "任意密码都可以";
      note.textContent = "演示模式：任意账号 + 任意密码可登录，首次输入自动创建账号。";
    } else {
      account.type = "email";
      account.placeholder = "name@example.com";
      account.autocomplete = "email";
      label.textContent = "邮箱";
      password.placeholder = "请输入密码";
      note.textContent = "请使用注册邮箱和密码登录，没有账号请先注册。";
    }
  } catch (error) {
    // 网络异常时保留默认演示登录提示。
  }
}

function bindEvents() {
  $$("[data-auth-tab]").forEach((tab) => {
    tab.addEventListener("click", () => switchAuthTab(tab.dataset.authTab));
  });

  $("#loginForm").addEventListener("submit", handleLogin);
  $("#registerForm").addEventListener("submit", handleRegister);
  $("#logoutBtn").addEventListener("click", () => logout(true));

  $("#openAccountBtn").addEventListener("click", openAccountModal);
  $("#createAccountForm").addEventListener("submit", handleCreateAccount);
  $("#depositForm").addEventListener("submit", handleDeposit);
  $("#withdrawForm").addEventListener("submit", handleWithdraw);
  $("#transferForm").addEventListener("submit", prepareTransferReview);
  $("#reviewBackBtn").addEventListener("click", backToTransferForm);
  $("#reviewConfirmBtn").addEventListener("click", confirmTransfer);

  $("#refreshBtn").addEventListener("click", () => refreshAll(true));
  $("#refreshTxBtn").addEventListener("click", () => refreshAll(false));
  $("#typeFilter").addEventListener("change", (event) => {
    state.filterType = event.target.value;
    state.page = 0;
    renderTransactions();
  });
  $("#prevPageBtn").addEventListener("click", () => changePage(-1));
  $("#nextPageBtn").addEventListener("click", () => changePage(1));

  document.addEventListener("click", (event) => {
    const actionButton = event.target.closest("[data-action]");
    if (actionButton) {
      handleAction(actionButton.dataset.action);
    }
    const quickAmount = event.target.closest(".quick-amounts button");
    if (quickAmount) {
      const target = quickAmount.closest(".quick-amounts").dataset.target;
      const input = $("#" + target);
      input.value = quickAmount.textContent;
      input.focus();
    }
    const closeButton = event.target.closest("[data-close-modal]");
    if (closeButton) {
      closeModals();
    }
  });

  $("#modalBackdrop").addEventListener("click", (event) => {
    if (event.target === $("#modalBackdrop")) {
      closeModals();
    }
  });

  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      closeModals();
    }
  });

  $("#accountCards").addEventListener("click", (event) => {
    const copyButton = event.target.closest("[data-copy]");
    if (copyButton) {
      event.stopPropagation();
      copyText(copyButton.dataset.copy);
      return;
    }
    const card = event.target.closest("[data-account]");
    if (card) {
      selectAccount(card.dataset.account);
    }
  });

  $("#accountCards").addEventListener("keydown", (event) => {
    if (event.key !== "Enter" && event.key !== " ") {
      return;
    }
    const card = event.target.closest("[data-account]");
    if (card) {
      event.preventDefault();
      selectAccount(card.dataset.account);
    }
  });
}

function switchAuthTab(mode) {
  $$("[data-auth-tab]").forEach((tab) => {
    tab.classList.toggle("active", tab.dataset.authTab === mode);
  });
  $("#loginForm").classList.toggle("hidden", mode !== "login");
  $("#registerForm").classList.toggle("hidden", mode !== "register");
}

async function handleLogin(event) {
  event.preventDefault();
  const button = $("#loginSubmit");
  setBusy(button, true, "登录中...");
  try {
    const data = await api("/api/auth/login", {
      method: "POST",
      body: JSON.stringify({
        email: $("#loginEmail").value.trim(),
        password: $("#loginPassword").value
      })
    });
    await setAuth(data, "登录成功，欢迎回来");
    $("#loginForm").reset();
  } catch (error) {
    showToast(error.message, "error");
  } finally {
    setBusy(button, false);
  }
}

async function handleRegister(event) {
  event.preventDefault();
  const password = $("#registerPassword").value;
  if (password !== $("#registerConfirm").value) {
    showToast("两次输入的密码不一致", "error");
    return;
  }
  const button = $("#registerSubmit");
  setBusy(button, true, "创建中...");
  try {
    const data = await api("/api/auth/register", {
      method: "POST",
      body: JSON.stringify({
        email: $("#registerEmail").value.trim(),
        password,
        fullName: $("#registerName").value.trim()
      })
    });
    await setAuth(data, "注册成功，欢迎加入 FinLedger");
    $("#registerForm").reset();
  } catch (error) {
    showToast(error.message, "error");
  } finally {
    setBusy(button, false);
  }
}

async function setAuth(data, message) {
  state.token = data.token;
  state.user = data.user;
  localStorage.setItem(TOKEN_KEY, data.token);
  localStorage.setItem(USER_KEY, JSON.stringify(data.user));
  showDashboard();
  renderUser();
  await loadAccounts();
  showToast(message);
}

function logout(showMessage) {
  state.token = "";
  state.user = null;
  state.accounts = [];
  state.selectedAccount = null;
  state.transactions = [];
  state.totalElements = 0;
  state.page = 0;
  state.pendingTransfer = null;
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
  closeModals();
  showAuth();
  if (showMessage) {
    showToast("已退出登录");
  }
}

function showAuth() {
  $("#authView").classList.remove("hidden");
  $("#dashboardView").classList.add("hidden");
  switchAuthTab("login");
}

function showDashboard() {
  $("#authView").classList.add("hidden");
  $("#dashboardView").classList.remove("hidden");
  updateGreeting();
}

function renderUser() {
  if (!state.user) {
    return;
  }
  const name = state.user.fullName || "用户";
  $("#userName").textContent = name;
  $("#userEmail").textContent = state.user.email || "--";
  $("#userInitial").textContent = name.trim().slice(0, 1) || "用";
}

function updateGreeting() {
  const hour = new Date().getHours();
  let greeting = "晚上好";
  if (hour < 6) {
    greeting = "夜深了";
  } else if (hour < 12) {
    greeting = "上午好";
  } else if (hour < 14) {
    greeting = "中午好";
  } else if (hour < 18) {
    greeting = "下午好";
  }
  const name = state.user?.fullName || "";
  $("#greeting").textContent = name ? `${greeting}，${name}` : greeting;
  $("#todayLabel").textContent = new Intl.DateTimeFormat("zh-CN", {
    year: "numeric",
    month: "long",
    day: "numeric",
    weekday: "long"
  }).format(new Date());
}

async function loadAccounts(preferredNumber) {
  try {
    const accounts = await api("/api/accounts");
    state.accounts = accounts || [];
    const currentNumber = preferredNumber || state.selectedAccount?.accountNumber;
    state.selectedAccount = state.accounts.find((account) => account.accountNumber === currentNumber)
      || state.accounts[0]
      || null;
    renderAccountCards();
    if (state.selectedAccount) {
      await loadTransactions();
    } else {
      state.transactions = [];
      state.totalElements = 0;
      state.page = 0;
      renderSummary();
      renderChart();
      renderTransactions();
    }
  } catch (error) {
    showToast(error.message, "error");
  }
}

async function loadTransactions() {
  if (!state.selectedAccount) {
    return;
  }
  try {
    const data = await api(
      `/api/accounts/${encodeURIComponent(state.selectedAccount.accountNumber)}/transactions?page=0&size=100`
    );
    state.transactions = data.content || [];
    state.totalElements = data.totalElements || 0;
    state.page = 0;
    renderSummary();
    renderChart();
    renderTransactions();
  } catch (error) {
    showToast(error.message, "error");
  }
}

function renderAccountCards() {
  const wrap = $("#accountCards");
  if (!state.accounts.length) {
    wrap.innerHTML = `
      <div class="empty-accounts">
        <strong>还没有账户</strong>
        <p>开立第一个账户，开始体验存款、取款和转账。</p>
        <button type="button" class="secondary-btn" id="emptyOpenAccount">
          <svg><use href="#i-plus"></use></svg>开立第一个账户
        </button>
      </div>`;
    $("#emptyOpenAccount").addEventListener("click", openAccountModal);
    return;
  }

  wrap.innerHTML = state.accounts.map((account) => {
    const selected = state.selectedAccount?.accountNumber === account.accountNumber;
    const statusClass = account.status === "ACTIVE" ? "active" : account.status === "FROZEN" ? "frozen" : "closed";
    return `
      <div class="account-card ${selected ? "selected" : ""}" data-account="${escapeHtml(account.accountNumber)}"
           role="button" tabindex="0" aria-label="选择账户 ${escapeHtml(account.accountNumber)}">
        <div class="account-top">
          <span class="account-currency">
            <span class="currency-chip">${escapeHtml(account.currency)}</span>
            ${escapeHtml(currencyLabel(account.currency))}
          </span>
          <span class="account-status ${statusClass}">${escapeHtml(statusLabel(account.status))}</span>
        </div>
        <strong class="account-balance">${money(account.balance, account.currency)}</strong>
        <div class="account-number">
          <span>${escapeHtml(account.accountNumber)}</span>
          <button type="button" class="icon-btn" data-copy="${escapeHtml(account.accountNumber)}" title="复制账户号" aria-label="复制账户号">
            <svg><use href="#i-copy"></use></svg>
          </button>
        </div>
        <span class="account-meta">开立于 ${formatDate(account.createdAt).slice(0, 10)}</span>
      </div>`;
  }).join("");
}

function selectAccount(accountNumber) {
  const account = state.accounts.find((item) => item.accountNumber === accountNumber);
  if (!account) {
    return;
  }
  state.selectedAccount = account;
  renderAccountCards();
  loadTransactions();
}

function renderSummary() {
  const account = state.selectedAccount;
  if (!account) {
    $("#summaryBalance").textContent = "¥0.00";
    $("#summaryAccountLabel").textContent = "--";
    $("#summaryCurrency").textContent = "--";
    $("#summaryIn").textContent = "¥0.00";
    $("#summaryOut").textContent = "¥0.00";
    $("#summaryCount").textContent = "0";
    return;
  }

  let inflow = 0;
  let outflow = 0;
  state.transactions.forEach((transaction) => {
    const delta = signedDelta(transaction, account);
    if (delta > 0) {
      inflow += delta;
    } else {
      outflow += Math.abs(delta);
    }
  });

  $("#summaryBalance").textContent = money(account.balance, account.currency);
  $("#summaryAccountLabel").textContent = `尾号 ${last4(account.accountNumber)}`;
  $("#summaryCurrency").textContent = currencyLabel(account.currency);
  $("#summaryIn").textContent = money(inflow, account.currency);
  $("#summaryOut").textContent = money(outflow, account.currency);
  $("#summaryCount").textContent = String(state.transactions.length);
}

function renderChart() {
  const svg = $("#balanceChart");
  const empty = $("#chartEmpty");
  const account = state.selectedAccount;
  $("#chartAccountLabel").textContent = account ? `尾号 ${last4(account.accountNumber)}` : "--";

  if (!account || !state.transactions.length) {
    svg.innerHTML = "";
    empty.classList.remove("hidden");
    $("#chartRange").textContent = "最近 30 笔";
    return;
  }

  const recent = [...state.transactions]
    .slice(0, 30)
    .sort((left, right) => String(left.createdAt).localeCompare(String(right.createdAt)));
  const deltas = recent.map((transaction) => signedDelta(transaction, account));
  const startBalance = Number(account.balance) - deltas.reduce((sum, value) => sum + value, 0);
  const values = [startBalance];
  deltas.forEach((delta) => values.push(values[values.length - 1] + delta));

  if (values.length < 2) {
    svg.innerHTML = "";
    empty.classList.remove("hidden");
    return;
  }
  empty.classList.add("hidden");

  const width = 640;
  const height = 230;
  const padding = { left: 18, right: 18, top: 18, bottom: 30 };
  const graphBottom = height - padding.bottom;
  const graphHeight = graphBottom - padding.top;
  const minValue = Math.min(...values);
  const maxValue = Math.max(...values);
  const range = maxValue - minValue || Math.max(Math.abs(maxValue), 1);
  const safeMin = minValue - range * 0.12;
  const safeMax = maxValue + range * 0.12;
  const xAt = (index) => padding.left + (index * (width - padding.left - padding.right)) / (values.length - 1);
  const yAt = (value) => graphBottom - ((value - safeMin) / (safeMax - safeMin)) * graphHeight;

  const linePath = values.map((value, index) => `${index === 0 ? "M" : "L"} ${xAt(index).toFixed(1)} ${yAt(value).toFixed(1)}`).join(" ");
  const areaPath = `${linePath} L ${xAt(values.length - 1).toFixed(1)} ${graphBottom} L ${xAt(0).toFixed(1)} ${graphBottom} Z`;

  const grid = [0.25, 0.5, 0.75].map((ratio) => {
    const y = padding.top + graphHeight * ratio;
    return `<line x1="${padding.left}" y1="${y}" x2="${width - padding.right}" y2="${y}" stroke="#eef2f7" stroke-width="1"/>`;
  }).join("");

  const dots = values.map((value, index) => {
    const isLast = index === values.length - 1;
    return `<circle cx="${xAt(index).toFixed(1)}" cy="${yAt(value).toFixed(1)}" r="${isLast ? 4.4 : 3}"
      fill="${isLast ? "#0f766e" : "#ffffff"}" stroke="#0f766e" stroke-width="${isLast ? 0 : 2}"/>`;
  }).join("");

  const firstDate = formatAxisDate(recent[0].createdAt);
  const lastDate = formatAxisDate(recent[recent.length - 1].createdAt);
  const labels = `
    <text x="${padding.left}" y="${height - 8}" fill="#94a3b8" stroke="none" font-size="10">${firstDate}</text>
    <text x="${width - padding.right}" y="${height - 8}" text-anchor="end" fill="#94a3b8" stroke="none" font-size="10">${lastDate}</text>`;

  svg.innerHTML = `
    <defs>
      <linearGradient id="chartFill" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0%" stop-color="#14b8a6" stop-opacity="0.24"/>
        <stop offset="100%" stop-color="#14b8a6" stop-opacity="0"/>
      </linearGradient>
    </defs>
    ${grid}
    <path d="${areaPath}" fill="url(#chartFill)" stroke="none"/>
    <path d="${linePath}" fill="none" stroke="#0f766e" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>
    ${dots}
    ${labels}`;
  $("#chartRange").textContent = `最近 ${recent.length} 笔`;
}

function renderTransactions() {
  const empty = $("#txEmpty");
  const tableWrap = $("#txTableWrap");
  const body = $("#txTableBody");
  const all = state.transactions;
  const filtered = state.filterType === "ALL"
    ? all
    : all.filter((transaction) => transaction.type === state.filterType);
  const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  state.page = Math.max(0, Math.min(state.page, totalPages - 1));
  const pageItems = filtered.slice(state.page * PAGE_SIZE, (state.page + 1) * PAGE_SIZE);

  $("#paginationInfo").textContent = all.length
    ? (state.totalElements > all.length
      ? `共 ${state.totalElements} 笔 · 已加载最近 ${all.length} 笔`
      : `共 ${state.totalElements || filtered.length} 笔`)
    : "共 0 笔";
  $("#pageIndicator").textContent = `${state.page + 1} / ${totalPages}`;
  $("#prevPageBtn").disabled = state.page === 0;
  $("#nextPageBtn").disabled = state.page >= totalPages - 1;

  if (!pageItems.length) {
    body.innerHTML = "";
    tableWrap.classList.add("hidden");
    empty.classList.remove("hidden");
    return;
  }

  empty.classList.add("hidden");
  tableWrap.classList.remove("hidden");
  body.innerHTML = pageItems.map((transaction) => transactionRow(transaction)).join("");
}

function transactionRow(transaction) {
  const account = state.selectedAccount;
  const amount = Number(transaction.amount);
  let label = TYPE_LABELS[transaction.type] || transaction.type;
  let typeClass = transaction.type.toLowerCase();
  let positive = false;
  let relation = "—";

  if (transaction.type === "DEPOSIT") {
    positive = true;
    relation = `存入 ${shortAccount(transaction.toAccountNumber)}`;
  } else if (transaction.type === "WITHDRAW") {
    relation = `取出 ${shortAccount(transaction.fromAccountNumber)}`;
  } else if (transaction.type === "TRANSFER") {
    const incoming = transaction.toAccountNumber === account.accountNumber;
    positive = incoming;
    label = incoming ? "转入" : "转出";
    typeClass = incoming ? "in" : "out";
    relation = `${shortAccount(transaction.fromAccountNumber)} → ${shortAccount(transaction.toAccountNumber)}`;
  }

  return `
    <tr>
      <td class="tx-time">${formatDate(transaction.createdAt)}</td>
      <td><span class="tx-type tx-type-${typeClass}"><i></i>${label}</span></td>
      <td class="tx-amount ${positive ? "positive" : "negative"}">${positive ? "+" : "−"}${money(amount, account.currency)}</td>
      <td>${escapeHtml(relation)}</td>
      <td>${escapeHtml(transaction.description || "—")}</td>
      <td><span class="tx-link" title="${escapeHtml(transaction.referenceNo)}">${shortReference(transaction.referenceNo)}</span></td>
    </tr>`;
}

function changePage(delta) {
  const all = state.transactions;
  const filtered = state.filterType === "ALL" ? all : all.filter((transaction) => transaction.type === state.filterType);
  const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  state.page = Math.max(0, Math.min(totalPages - 1, state.page + delta));
  renderTransactions();
  $(".transactions-panel").scrollIntoView({ behavior: "smooth", block: "start" });
}

function openAccountModal() {
  $("#createAccountForm").reset();
  openModal("accountModal");
}

async function handleCreateAccount(event) {
  event.preventDefault();
  const button = $("#createAccountSubmit");
  setBusy(button, true, "开户中...");
  try {
    const account = await api("/api/accounts", {
      method: "POST",
      body: JSON.stringify({ currency: $("#newAccountCurrency").value })
    });
    closeModals();
    await loadAccounts(account.accountNumber);
    showToast("账户已开立");
  } catch (error) {
    showToast(error.message, "error");
  } finally {
    setBusy(button, false);
  }
}

async function handleDeposit(event) {
  event.preventDefault();
  const account = state.selectedAccount;
  const amount = Number($("#depositAmount").value);
  if (!account || !amount || amount <= 0) {
    showToast("请输入大于 0 的金额", "error");
    return;
  }
  const button = $("#depositSubmit");
  setBusy(button, true, "存入中...");
  try {
    await api(`/api/accounts/${encodeURIComponent(account.accountNumber)}/deposit`, {
      method: "POST",
      headers: { "Idempotency-Key": makeKey("deposit") },
      body: JSON.stringify({
        amount,
        description: $("#depositDescription").value.trim() || null
      })
    });
    closeModals();
    await loadAccounts(account.accountNumber);
    showToast("资金已存入");
  } catch (error) {
    showToast(error.message, "error");
  } finally {
    setBusy(button, false);
  }
}

async function handleWithdraw(event) {
  event.preventDefault();
  const account = state.selectedAccount;
  const amount = Number($("#withdrawAmount").value);
  if (!account || !amount || amount <= 0) {
    showToast("请输入大于 0 的金额", "error");
    return;
  }
  const button = $("#withdrawSubmit");
  setBusy(button, true, "取出中...");
  try {
    await api(`/api/accounts/${encodeURIComponent(account.accountNumber)}/withdraw`, {
      method: "POST",
      headers: { "Idempotency-Key": makeKey("withdraw") },
      body: JSON.stringify({
        amount,
        description: $("#withdrawDescription").value.trim() || null
      })
    });
    closeModals();
    await loadAccounts(account.accountNumber);
    showToast("资金已取出");
  } catch (error) {
    showToast(error.message, "error");
  } finally {
    setBusy(button, false);
  }
}

function prepareTransferReview(event) {
  event.preventDefault();
  const account = state.selectedAccount;
  const toAccount = $("#transferTo").value.trim();
  const amount = Number($("#transferAmount").value);
  if (!account) {
    showToast("请先开立账户", "error");
    return;
  }
  if (!toAccount) {
    showToast("请输入转入账户号", "error");
    return;
  }
  if (toAccount === account.accountNumber) {
    showToast("转出账户和转入账户不能相同", "error");
    return;
  }
  if (!amount || amount <= 0) {
    showToast("请输入大于 0 的金额", "error");
    return;
  }

  state.pendingTransfer = {
    fromAccount: account.accountNumber,
    toAccount,
    amount,
    description: $("#transferDescription").value.trim(),
    idempotencyKey: makeKey("transfer")
  };

  $("#reviewAmount").textContent = money(amount, account.currency);
  $("#reviewFrom").textContent = account.accountNumber;
  $("#reviewTo").textContent = toAccount;
  $("#reviewDescription").textContent = state.pendingTransfer.description || "无";
  $("#transferForm").classList.add("hidden");
  $("#transferReview").classList.remove("hidden");
}

function backToTransferForm() {
  $("#transferReview").classList.add("hidden");
  $("#transferForm").classList.remove("hidden");
}

async function confirmTransfer() {
  if (!state.pendingTransfer) {
    return;
  }
  const button = $("#reviewConfirmBtn");
  setBusy(button, true, "转账中...");
  const transfer = state.pendingTransfer;
  try {
    await api("/api/transfers", {
      method: "POST",
      headers: { "Idempotency-Key": transfer.idempotencyKey },
      body: JSON.stringify({
        fromAccountNumber: transfer.fromAccount,
        toAccountNumber: transfer.toAccount,
        amount: transfer.amount,
        description: transfer.description || null
      })
    });
    closeModals();
    await loadAccounts(transfer.fromAccount);
    showToast("转账成功");
  } catch (error) {
    showToast(error.message, "error");
  } finally {
    setBusy(button, false);
  }
}

async function refreshAll(showSuccess) {
  if (!state.selectedAccount) {
    await loadAccounts();
  } else {
    await loadAccounts(state.selectedAccount.accountNumber);
  }
  if (showSuccess) {
    showToast("数据已刷新");
  }
}

function openModal(id) {
  $$(".modal").forEach((modal) => modal.classList.add("hidden"));
  $("#modalBackdrop").classList.remove("hidden");
  $("#" + id).classList.remove("hidden");
  document.body.classList.add("modal-open");
}

function closeModals() {
  $$(".modal").forEach((modal) => modal.classList.add("hidden"));
  $("#modalBackdrop").classList.add("hidden");
  document.body.classList.remove("modal-open");
  state.pendingTransfer = null;
  $("#transferForm").classList.remove("hidden");
  $("#transferReview").classList.add("hidden");
}

function handleAction(action) {
  if (action === "overview") {
    closeModals();
    window.scrollTo({ top: 0, behavior: "smooth" });
    return;
  }
  if (!state.selectedAccount) {
    showToast("请先开立账户", "error");
    openAccountModal();
    return;
  }
  if (action === "deposit") {
    $("#depositForm").reset();
    $("#depositAccountLabel").textContent = `当前账户：${state.selectedAccount.accountNumber}`;
    $("#depositCurrency").textContent = currencySymbol(state.selectedAccount.currency);
    openModal("depositModal");
  } else if (action === "withdraw") {
    $("#withdrawForm").reset();
    $("#withdrawAccountLabel").textContent = `当前账户：${state.selectedAccount.accountNumber}`;
    $("#withdrawCurrency").textContent = currencySymbol(state.selectedAccount.currency);
    openModal("withdrawModal");
  } else if (action === "transfer") {
    $("#transferForm").reset();
    $("#transferFrom").value = state.selectedAccount.accountNumber;
    $("#transferCurrency").textContent = currencySymbol(state.selectedAccount.currency);
    openModal("transferModal");
  }
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.body && !headers["Content-Type"]) {
    headers["Content-Type"] = "application/json";
  }
  if (state.token) {
    headers.Authorization = `Bearer ${state.token}`;
  }

  let response;
  try {
    response = await fetch(path, { ...options, headers });
  } catch (error) {
    throw new Error("网络异常，请稍后重试");
  }

  const text = await response.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch (error) {
      data = { message: text };
    }
  }

  if (!response.ok) {
    if (response.status === 401 && state.token) {
      logout(false);
      showToast("登录已过期，请重新登录", "error");
    }
    throw new Error(data?.message || "请求失败，请稍后重试");
  }
  return data;
}

function makeKey(prefix) {
  const random = (globalThis.crypto && crypto.randomUUID)
    ? crypto.randomUUID()
    : `${Date.now()}-${Math.random().toString(16).slice(2)}`;
  return `${prefix}-${random}`.slice(0, 72);
}

function setBusy(button, busy, text) {
  if (!button) {
    return;
  }
  if (busy) {
    if (!button.dataset.originalHtml) {
      button.dataset.originalHtml = button.innerHTML;
    }
    button.disabled = true;
    button.innerHTML = `<span>${text || "处理中..."}</span>`;
  } else {
    button.disabled = false;
    if (button.dataset.originalHtml) {
      button.innerHTML = button.dataset.originalHtml;
      delete button.dataset.originalHtml;
    }
  }
}

function showToast(message, type = "success") {
  const toast = $("#toast");
  toast.classList.remove("hidden");
  toast.classList.toggle("error", type === "error");
  $("#toastMessage").textContent = message;
  const use = toast.querySelector(".toast-icon use");
  use.setAttribute("href", type === "error" ? "#i-alert" : "#i-check");
  clearTimeout(state.toastTimer);
  state.toastTimer = setTimeout(() => toast.classList.add("hidden"), 3200);
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
    showToast("账户号已复制");
  } catch (error) {
    const textarea = document.createElement("textarea");
    textarea.value = text;
    textarea.style.position = "fixed";
    textarea.style.opacity = "0";
    document.body.appendChild(textarea);
    textarea.select();
    document.execCommand("copy");
    textarea.remove();
    showToast("账户号已复制");
  }
}

function signedDelta(transaction, account) {
  const amount = Number(transaction.amount);
  if (transaction.type === "DEPOSIT") {
    return amount;
  }
  if (transaction.type === "WITHDRAW") {
    return -amount;
  }
  if (transaction.type === "TRANSFER") {
    if (transaction.toAccountNumber === account.accountNumber) {
      return amount;
    }
    if (transaction.fromAccountNumber === account.accountNumber) {
      return -amount;
    }
  }
  return 0;
}

function money(value, currency) {
  const code = currency || "CNY";
  return new Intl.NumberFormat("zh-CN", {
    style: "currency",
    currency: code,
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
  }).format(Number(value || 0));
}

function currencySymbol(code) {
  return CURRENCY_SYMBOLS[code] || code;
}

function currencyLabel(code) {
  return CURRENCY_LABELS[code] || code;
}

function statusLabel(status) {
  return STATUS_LABELS[status] || status;
}

function formatDate(value) {
  if (!value) {
    return "--";
  }
  return String(value).replace("T", " ").slice(0, 16);
}

function formatAxisDate(value) {
  if (!value) {
    return "--";
  }
  return String(value).replace("T", " ").slice(5, 19);
}

function last4(value) {
  return String(value || "").slice(-4);
}

function shortAccount(value) {
  if (!value) {
    return "—";
  }
  return `${value.slice(0, 6)}…${value.slice(-4)}`;
}

function shortReference(value) {
  if (!value) {
    return "—";
  }
  return value.length > 12 ? `${value.slice(0, 12)}…` : value;
}

function escapeHtml(value) {
  return String(value ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#039;");
}

init();
