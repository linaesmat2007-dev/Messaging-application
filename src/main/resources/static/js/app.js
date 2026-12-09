
// Member 4: app logic
//
// Message status:
// pending   = recipient has not received the message
// delivered = recipient's device received the message
// read      = recipient opened the conversation and viewed the message
//
// ACK only confirms that the server stored the message.
// It does NOT mean the recipient received or read it.

var socket = null;
var myName = "";
var myPassword = "";
var protocolName = "";
var lastSeq = 0;

var outbox = [];
var authType = "LOGIN";
var wantConnection = false;
var loggedInOnce = false;
var loggedIn = false;

var reconnectTimer = null;
var reconnectDelay = 1000;
var pingTimer = null;
var lastHeard = 0;

function el(id) {
  return document.getElementById(id);
}

function setError(text) {
  el("login-error").textContent = text;
}

// ---------- Small helpers ----------

function toast(text) {
  var box = el("toast");

  if (!box) {
    box = document.createElement("div");
    box.id = "toast";
    document.body.appendChild(box);
  }

  box.textContent = text;
  box.classList.add("show");

  clearTimeout(box.hideTimer);

  box.hideTimer = setTimeout(function () {
    box.classList.remove("show");
  }, 3000);
}

function setBanner(text) {
  var bar = el("conn-banner");

  if (!bar) {
    bar = document.createElement("div");
    bar.id = "conn-banner";
    document.body.appendChild(bar);
  }

  bar.textContent = text;
  bar.style.display = text ? "block" : "none";
}

function newId() {
  return Date.now().toString(36) + "-" +
    Math.random().toString(36).slice(2, 10);
}

function makeMessage(type, to, body) {
  return {
    type: type,
    id: newId(),
    seq: 0,
    from: myName,
    to: to,
    ts: Date.now(),
    body: body
  };
}

// ---------- Protocol ----------

function encodeMsg(msg) {
  if (!window.ChatProtocols || !window.ChatProtocols[protocolName]) {
    throw new Error("Protocol not loaded: " + protocolName);
  }

  return window.ChatProtocols[protocolName].encode(msg);
}

function decodeMsg(text) {
  if (!window.ChatProtocols || !window.ChatProtocols[protocolName]) {
    throw new Error("Protocol not loaded: " + protocolName);
  }

  return window.ChatProtocols[protocolName].decode(text);
}

function sendMsg(msg) {
  if (!socket || socket.readyState !== WebSocket.OPEN) {
    throw new Error("WebSocket is not connected");
  }

  socket.send(encodeMsg(msg));
}

// ---------- Delivery and read receipts ----------

// Receipt messages refer to the ORIGINAL message ID.
// The backend must recognize these as receipts, not normal chat messages.
// Receipts already accepted by the socket ("READ:<id>"): never sent twice.
var sentReceipts = {};
// Receipts that could not be sent (we were offline): flushed right after the next login.
var sentReceipts = {};
var pendingReceipts = [];

function queueReceipt(key, receipt) {
  for (var i = 0; i < pendingReceipts.length; i++) {
    if (pendingReceipts[i].key === key) {
      return;
    }
  }

  pendingReceipts.push({ key: key, receipt: receipt });
}

function sendReceipt(type, originalMessageId, originalSender) {
  if (!originalMessageId || !originalSender) {
    return;
  }

  // Group receipts are not tracked (ticks apply to direct chats only).
  if (originalSender.charAt(0) === "#") {
    return;
  }

  var key = type + ":" + originalMessageId;

  if (sentReceipts[key]) {
    return;
  }

  var receipt = {
    type: type,
    id: originalMessageId,
    seq: 0,
    from: myName,
    to: originalSender,
    ts: Date.now(),
    body: ""
  };

  if (!loggedIn) {
    queueReceipt(key, receipt);
    return;
  }

  try {
    sendMsg(receipt);
    sentReceipts[key] = true;
  } catch (e) {
    // Socket is down: keep the receipt and send it after we log in again.
    queueReceipt(key, receipt);
  }
}

// Called after every successful login: sends receipts that were waiting.
function flushReceipts() {
  var waiting = pendingReceipts;
  pendingReceipts = [];

  for (var i = 0; i < waiting.length; i++) {
    if (sentReceipts[waiting[i].key]) {
      continue;
    }

    try {
      sendMsg(waiting[i].receipt);
      sentReceipts[waiting[i].key] = true;
    } catch (e) {
      queueReceipt(waiting[i].key, waiting[i].receipt);
    }
  }
}

// Marks every received message of the open direct chat as read.
function markOpenChatRead() {
  if (currentChat === "" || currentChat.charAt(0) === "#" ||
      el("chat-screen").classList.contains("hidden")) {
    return;
  }

  var list = chats[currentChat] || [];

  for (var i = 0; i < list.length; i++) {
    if (list[i].from !== myName) {
      sendReadReceipt(list[i].id);
    }
  }
}

// The user came back to the tab: whatever is on screen is now seen.
document.addEventListener("visibilitychange", function () {
  if (!document.hidden) {
    markOpenChatRead();
  }
});

function sendDeliveredReceipt(originalMessageId, originalSender) {
  sendReceipt("DELIVERED", originalMessageId, originalSender);
}

function sendReadReceipt(originalMessageId) {
  for (var chatName in chats) {
    var list = chats[chatName] || [];

    for (var i = 0; i < list.length; i++) {
      var message = list[i];

      if (message.id === originalMessageId && message.from !== myName) {
        if (chatName.charAt(0) !== "#") {
          sendReceipt("READ", originalMessageId, message.from);
        }
        return;
      }
    }
  }
}

// Group messages have no per-member receipts: the server ACK gives them one tick.
// Re-send receipts for incoming direct messages after history has loaded.
// This recovers receipts that may have been lost during a disconnection.
function resendReceiptsFromHistory() {
  for (var chatName in chats) {
    if (chatName.charAt(0) === "#") {
      continue;
    }

    var list = chats[chatName] || [];

    for (var i = 0; i < list.length; i++) {
      var message = list[i];

      if (message.from === myName) {
        continue;
      }

      sendDeliveredReceipt(message.id, message.from);

      if (chatName === currentChat &&
          !el("chat-screen").classList.contains("hidden") &&
          !document.hidden) {
        sendReadReceipt(message.id);
      }
    }
  }
}

function markGroupMessageStored(id) {
  for (var name in chats) {
    if (name.charAt(0) !== "#") {
      continue;
    }

    for (var i = 0; i < chats[name].length; i++) {
      if (chats[name][i].id === id) {
        setStatus(id, "delivered");
        return;
      }
    }
  }
}

// ---------- Outbox ----------

function trySend(msg) {
  if (!loggedIn) {
    return;
  }

  try {
    sendMsg(msg);
  } catch (e) {
    console.warn("Will retry later:", e.message);
  }
}

function flushOutbox() {
  for (var i = 0; i < outbox.length; i++) {
    trySend(outbox[i]);
  }
}

function removeFromOutbox(id) {
  for (var i = 0; i < outbox.length; i++) {
    if (outbox[i].id === id) {
      outbox.splice(i, 1);
      return;
    }
  }
}

// ---------- Connecting ----------

function connectAndSend(type) {
  var name = el("username").value.trim();
  var pass = el("password").value;
  var proto = el("protocol").value;

  if (!/^[A-Za-z0-9_]{1,20}$/.test(name)) {
    setError("Username: 1-20 characters, letters, numbers or _");
    return;
  }

  if (pass === "") {
    setError("Please enter a password");
    return;
  }

  if (location.protocol === "file:") {
    myName = name;
    el("my-name").textContent = myName;
    setError("");
    showScreen("contacts-screen");
    renderContacts("rokia:1,lina:1,omar:0,sara:1,nour:0", myName);
    renderGroups();
    return;
  }

  myName = name;
  myPassword = pass;
  protocolName = proto;
  authType = type;
  wantConnection = true;
  loggedInOnce = false;
  reconnectDelay = 1000;

  setError("Connecting...");
  openSocket();
}

function openSocket() {
  clearTimeout(reconnectTimer);
  detachSocket();

  var ws = new WebSocket("ws://" + location.host + "/ws/" + protocolName);
  socket = ws;

  ws.onopen = function () {
    if (socket !== ws) {
      return;
    }

    console.log("Connected using protocol:", protocolName);
    lastHeard = Date.now();

    var msg = makeMessage(authType, "", myPassword);
    msg.seq = lastSeq;

    try {
      sendMsg(msg);
    } catch (e) {
      console.error("Send error:", e);
      setError(e.message);
    }
  };

  ws.onmessage = function (event) {
    if (socket !== ws) {
      return;
    }

    lastHeard = Date.now();

    var msg;

    try {
      msg = decodeMsg(event.data);
    } catch (e) {
      console.error("Decode error:", e);
      return;
    }

    handleServerMessage(msg);
  };

  ws.onerror = function (event) {
    console.error("WebSocket error:", event);
  };

  ws.onclose = function (event) {
    if (socket !== ws) {
      return;
    }

    console.log("WebSocket closed:", event.code, event.reason);
    socket = null;
    handleDisconnect();
  };
}

function detachSocket() {
  stopHeartbeat();
  loggedIn = false;

  if (socket) {
    var old = socket;
    socket = null;

    old.onopen = null;
    old.onmessage = null;
    old.onerror = null;
    old.onclose = null;

    try {
      old.close();
    } catch (e) {
      // Already closed.
    }
  }
}

function handleDisconnect() {
  stopHeartbeat();
  loggedIn = false;

  if (!wantConnection) {
    return;
  }

  if (!loggedInOnce) {
    wantConnection = false;
    setError("Cannot connect to the server");
    return;
  }

  setBanner("Offline - reconnecting...");

  reconnectTimer = setTimeout(function () {
    openSocket();
  }, reconnectDelay);

  reconnectDelay = Math.min(reconnectDelay * 2, 5000);
}

// ---------- Heartbeat ----------

function startHeartbeat() {
  stopHeartbeat();

  pingTimer = setInterval(function () {
    if (Date.now() - lastHeard > 10000) {
      console.warn("No data from server for 10 s: connection lost");
      detachSocket();
      handleDisconnect();
      return;
    }

    try {
      sendMsg(makeMessage("PING", "server", ""));
    } catch (e) {
      // Socket not open.
    }
  }, 4000);
}

function stopHeartbeat() {
  clearInterval(pingTimer);
  pingTimer = null;
}

window.addEventListener("offline", function () {
  if (wantConnection && loggedInOnce) {
    detachSocket();
    handleDisconnect();
  }
});

window.addEventListener("online", function () {
  if (wantConnection && loggedInOnce && !loggedIn) {
    reconnectDelay = 1000;
    openSocket();
  }
});

// ---------- Messages from the server ----------

function handleServerMessage(msg) {
  console.log("Handling:", msg.type, msg);

  if (msg.type === "AUTH_OK") {
    loggedIn = true;
    loggedInOnce = true;
    authType = "LOGIN";
    reconnectDelay = 1000;

    // A new connection must be allowed to retry old receipts.
    sentReceipts = {};

    el("my-name").textContent = myName;
    setError("");
    setBanner("");

    if (!el("login-screen").classList.contains("hidden")) {
      showScreen("contacts-screen");
    }

    startHeartbeat();
    flushOutbox();
    flushReceipts();

  } else if (msg.type === "AUTH_FAIL") {
    wantConnection = false;
    setError(msg.body);
    detachSocket();

    if (loggedInOnce) {
      showScreen("login-screen");
    }

  } else if (msg.type === "USERS") {
    renderContacts(msg.body, myName);
    renderGroups();

  } else if (msg.type === "ERROR") {
    if (el("login-screen").classList.contains("hidden")) {
      toast(msg.body);
    } else {
      setError(msg.body);
    }

  } else if (msg.type === "GROUP_INFO") {
    addGroup(msg.to, msg.body.split(","));

  } else if (msg.type === "MSG") {
    var chat = msg.to.charAt(0) === "#"
      ? msg.to
      : (msg.from === myName ? msg.to : msg.from);

    // Direct messages start as pending and get ticks from receipts.
    // Group messages have no receipts: one tick = stored on the server.
    var isOwnGroupMsg = msg.from === myName && chat.charAt(0) === "#";
    addMessage(chat, msg.id, msg.from, msg.body, isOwnGroupMsg ? "delivered" : "pending");

    if (msg.from === myName) {
      removeFromOutbox(msg.id);
    } else if (msg.to.charAt(0) !== "#") {
      sendDeliveredReceipt(msg.id, msg.from);

      if (currentChat === chat &&
          !el("chat-screen").classList.contains("hidden")) {
        markIncomingMessageAsRead(msg.id, chat);
      }
    }

    if (msg.seq > lastSeq) {
      lastSeq = msg.seq;
    }

  } else if (msg.type === "ACK") {
    removeFromOutbox(msg.id);
    markGroupMessageStored(msg.id);

    // Keep the sync cursor up to date with our own sent messages too.
    if (msg.seq > lastSeq) {
      lastSeq = msg.seq;
    }

  } else if (msg.type === "DELIVERED") {
    setStatus(msg.id, "delivered");

  } else if (msg.type === "READ") {
    setStatus(msg.id, "read");

  } else if (msg.type === "HISTORY_END") {
    console.log("History loaded:", msg.body);

    // History is complete; retry receipts for all incoming direct messages.
    resendReceiptsFromHistory();

  } else if (msg.type === "PONG") {
    // lastHeard was already updated in onmessage.
  }
}

// ---------- Buttons ----------

el("login-btn").onclick = function () {
  connectAndSend("LOGIN");
};

el("register-btn").onclick = function () {
  connectAndSend("REGISTER");
};

function resetState() {
  lastSeq = 0;
  outbox = [];
  sentReceipts = {};
  pendingReceipts = [];
  myPassword = "";

  chats = {};
  seenIds = {};
  groups = {};
  onlineUsers = {};
  currentChat = "";

  el("contact-list").innerHTML = "";
  el("messages").innerHTML = "";
}

el("logout-btn").onclick = function () {
  wantConnection = false;
  clearTimeout(reconnectTimer);
  detachSocket();

  resetState();
  setBanner("");
  showScreen("login-screen");
  setError("");
};

// ---------- Sending chat messages ----------

function sendChat() {
  var input = el("msg-input");
  var text = input.value.trim();

  if (text === "" || currentChat === "") {
    return;
  }

  var chatName = currentChat;
  var msg = makeMessage("MSG", chatName, text);

  addMessage(chatName, msg.id, myName, text, "pending");
  input.value = "";

  if (location.protocol === "file:") {
    setTimeout(function () {
      setStatus(msg.id, "delivered");
    }, 600);

    setTimeout(function () {
      setStatus(msg.id, "read");
      addMessage(
        chatName,
        newId(),
        chatName,
        "Got it! (demo reply)",
        "pending"
      );
    }, 1500);

    return;
  }

  outbox.push(msg);
  trySend(msg);
}

el("send-btn").onclick = sendChat;

el("msg-input").onkeydown = function (event) {
  if (event.key === "Enter") {
    sendChat();
  }
};

// ---------- Creating groups ----------

el("create-group-btn").onclick = function () {
  var name = el("group-name").value.trim();
  var members = getSelectedMembers();
  var errorBox = el("group-error");

  if (!/^[A-Za-z0-9_]{1,20}$/.test(name)) {
    errorBox.textContent =
      "Group name: 1-20 characters, letters, numbers or _";
    return;
  }

  if (members.length < 2) {
    errorBox.textContent = "Pick at least 2 members";
    return;
  }

  var groupName = "#" + name;

  if (groups[groupName]) {
    errorBox.textContent = "This group already exists";
    return;
  }

  if (location.protocol === "file:") {
    addGroup(groupName, members.concat([myName]));
  } else {
    try {
      sendMsg(makeMessage("GROUP_CREATE", groupName, members.join(",")));
    } catch (e) {
      errorBox.textContent = "You are offline";
      return;
    }
  }

  showScreen("contacts-screen");
};
