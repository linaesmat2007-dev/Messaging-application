// Member 4: app logic
//
// Reliability in this file (matches the Team Plan):
//  - OUTBOX: every chat message we send is kept in `outbox` until the server's ACK arrives.
//  - RECONNECT: if the socket drops, we reconnect automatically and send LOGIN again,
//    carrying lastSeq ("the last message number I have") so the server sends what we missed.
//  - RE-SEND: after login we send everything still in the outbox again. The server stores an
//    id only once, so a message that was already stored is not duplicated (it just ACKs again).
//  - DEDUP: ui.js keeps `seenIds`, so a message that arrives twice is shown once.

var socket = null;
var myName = "";
var myPassword = "";          // kept in memory only, needed to log in again after a drop
var protocolName = "";
var lastSeq = 0;              // highest seq of a MSG we received

var outbox = [];              // MSG objects sent but not ACKed yet
var authType = "LOGIN";       // REGISTER only for the very first connection
var wantConnection = false;   // true while the user wants to be online (false after logout)
var loggedInOnce = false;     // true after the first AUTH_OK of this session
var loggedIn = false;         // true while the current socket is authenticated

var reconnectTimer = null;
var reconnectDelay = 1000;    // grows 1s, 2s, 4s, 5s, 5s ...
var pingTimer = null;
var lastHeard = 0;            // last time ANY frame arrived from the server

function el(id) {
  return document.getElementById(id);
}

function setError(text) {
  el("login-error").textContent = text;
}

// ---------- Small helpers for messages the user must see ----------

// Short message at the bottom of the screen (errors while logged in).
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

// Red bar at the top: "Reconnecting...".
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
  return Date.now().toString(36) + "-" + Math.random().toString(36).slice(2, 10);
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

// Use the protocol implementation from protocol.js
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

// ---------- Outbox ----------

// Try to send one outbox message. If we are offline it just stays in the outbox.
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

// Send everything that is still waiting for an ACK (called after every login).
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

  // same rule as the server (ChatSocketHandler.NAME_RULE)
  if (!/^[A-Za-z0-9_]{1,20}$/.test(name)) {
    setError("Username: 1-20 characters, letters, numbers or _");
    return;
  }

  if (pass === "") {
    setError("Please enter a password");
    return;
  }

  // Demo mode: page opened as a file, no server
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

// Opens a new WebSocket and sends REGISTER/LOGIN (with lastSeq) as soon as it is open.
function openSocket() {
  clearTimeout(reconnectTimer);
  detachSocket();

  var ws = new WebSocket("ws://" + location.host + "/ws/" + protocolName);
  socket = ws;

  ws.onopen = function () {
    if (socket !== ws) { return; }
    console.log("Connected using protocol:", protocolName);
    lastHeard = Date.now();

    var msg = makeMessage(authType, "", myPassword);
    msg.seq = lastSeq;  // offline sync: "send me everything after this"
    try {
      sendMsg(msg);
    } catch (e) {
      console.error("Send error:", e);
      setError(e.message);
    }
  };

  ws.onmessage = function (event) {
    if (socket !== ws) { return; }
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
    if (socket !== ws) { return; }  // an old socket we already replaced
    console.log("WebSocket closed:", event.code, event.reason);
    socket = null;
    handleDisconnect();
  };
}

// Forget the current socket without triggering our own handlers.
function detachSocket() {
  stopHeartbeat();
  loggedIn = false;
  if (socket) {
    var old = socket;
    socket = null;
    old.onopen = old.onmessage = old.onerror = old.onclose = null;
    try { old.close(); } catch (e) { /* already closed */ }
  }
}

// The connection is gone. Either give up (first attempt failed / user logged out) or reconnect.
function handleDisconnect() {
  stopHeartbeat();
  loggedIn = false;

  if (!wantConnection) {
    return;
  }

  if (!loggedInOnce) {
    // we never got in: show the problem on the login screen
    wantConnection = false;
    setError("Cannot connect to the server");
    return;
  }

  // we were logged in: keep the screen, show a banner, try again
  setBanner("Offline - reconnecting...");
  reconnectTimer = setTimeout(function () {
    openSocket();
  }, reconnectDelay);
  reconnectDelay = Math.min(reconnectDelay * 2, 5000);
}

// ---------- Heartbeat ----------
// With airplane mode the browser can take a long time to notice the dead socket.
// So every 4 s we send a PING; if we hear NOTHING for 10 s we treat the connection as dead.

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
    } catch (e) { /* socket not open */ }
  }, 4000);
}

function stopHeartbeat() {
  clearInterval(pingTimer);
  pingTimer = null;
}

// The browser tells us when the network goes away / comes back.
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
    authType = "LOGIN";        // after a successful REGISTER we must use LOGIN when reconnecting
    reconnectDelay = 1000;
    el("my-name").textContent = myName;
    setError("");
    setBanner("");

    // first login: go to contacts. On a reconnect the user stays where they are.
    if (!el("login-screen").classList.contains("hidden")) {
      showScreen("contacts-screen");
    }
    startHeartbeat();
    flushOutbox();             // re-send anything that was never ACKed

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

    addMessage(chat, msg.id, msg.from, msg.body, "sent");

    // Our own message came back (offline sync): the server HAS it, so it is as good as an ACK.
    if (msg.from === myName) {
      removeFromOutbox(msg.id);
      setStatus(msg.id, "sent");
    }

    if (msg.seq > lastSeq) {
      lastSeq = msg.seq;
    }

  } else if (msg.type === "ACK") {
    // Do NOT update lastSeq here: the ACK's seq may be higher than messages we have not received yet.
    removeFromOutbox(msg.id);
    setStatus(msg.id, "sent");

  } else if (msg.type === "HISTORY_END") {
    console.log("History loaded:", msg.body);

  } else if (msg.type === "PONG") {
    // lastHeard was already updated in onmessage
  }
}

// ---------- Buttons ----------

el("login-btn").onclick = function () {
  connectAndSend("LOGIN");
};

el("register-btn").onclick = function () {
  connectAndSend("REGISTER");
};

// Clears everything of the current user, so the next person starts clean.
function resetState() {
  lastSeq = 0;
  outbox = [];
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

  // Demo mode (no server)
  if (location.protocol === "file:") {
    setTimeout(function () {
      setStatus(msg.id, "sent");
    }, 600);

    setTimeout(function () {
      addMessage(chatName, newId(), chatName, "Got it! (demo reply)", "sent");
    }, 1500);

    return;
  }

  // Keep it in the outbox until the ACK arrives. If we are offline it is sent after reconnecting.
  outbox.push(msg);
  trySend(msg);
}

el("send-btn").onclick = sendChat;

el("msg-input").onkeydown = function (event) {
  if (event.key === "Enter") {
    sendChat();
  }
};

el("create-group-btn").onclick = function () {
  var name = el("group-name").value.trim();
  var members = getSelectedMembers();
  var errorBox = el("group-error");

  if (!/^[A-Za-z0-9_]{1,20}$/.test(name)) {
    errorBox.textContent = "Group name: 1-20 characters, letters, numbers or _";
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