// Member 4: app logic

var socket = null;      // the WebSocket connection to the server
var myName = "";        // logged-in username
var protocolName = "";  // "json" or "text"
var lastSeq = 0;        // last message number we have (used later for sync)

function el(id) {
  return document.getElementById(id);
}

function setError(text) {
  el("login-error").textContent = text;
}

// Unique message id (crypto.randomUUID does not work on plain http)
function newId() {
  return Date.now().toString(36) + "-" + Math.random().toString(36).slice(2, 10);
}

// Builds a message with the 7 fields from the team contract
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

// ---------- Encode / decode ----------
// JSON works now. CHT/1 will call M2's protocol.js once we know its function names.
function encodeMsg(msg) {
  if (protocolName === "json") {
    return JSON.stringify(msg);
  }
  throw new Error("CHT/1 is not connected yet");
}

function decodeMsg(text) {
  if (protocolName === "json") {
    return JSON.parse(text);
  }
  throw new Error("CHT/1 is not connected yet");
}

function sendMsg(msg) {
  socket.send(encodeMsg(msg));
}

// ---------- Login / Register ----------
// type is "LOGIN" or "REGISTER"
function connectAndSend(type) {
  var name = el("username").value.trim();
  var pass = el("password").value;
  var proto = el("protocol").value;

  if (!/^[A-Za-z0-9_.]{1,20}$/.test(name)) {
    setError("Username: 1-20 characters, letters, numbers, _ or .");
    return;
  }
  if (pass === "") {
    setError("Please enter a password");
    return;
  }
  if (location.protocol === "file:") {
    // DEMO MODE (no server): pretend the server accepted the login
    myName = name;
    el("my-name").textContent = myName;
    setError("");
    showScreen("contacts-screen");
    renderContacts("rokia:1,lina:1,omar:0,sara:1,nour:0", myName);
    return;
  }

  myName = name;
  protocolName = proto;
  setError("Connecting...");

  socket = new WebSocket("ws://" + location.host + "/ws/" + proto);

  socket.onopen = function () {
    var msg = makeMessage(type, "", pass);  // body = password
    msg.seq = lastSeq;                      // 0 on a new device
    try {
      sendMsg(msg);
    } catch (e) {
      setError(e.message);
      socket.close();
    }
  };

  socket.onmessage = function (event) {
    var msg;
    try {
      msg = decodeMsg(event.data);
    } catch (e) {
      setError("Bad message from server");
      return;
    }
    handleServerMessage(msg);
  };

  socket.onerror = function () {
    setError("Cannot connect to the server");
  };

  socket.onclose = function () {
    // If we were on the contacts screen, go back to login
    if (!el("contacts-screen").classList.contains("hidden")) {
      showScreen("login-screen");
      setError("Disconnected from the server");
    }
  };
}

// ---------- Messages from the server ----------
function handleServerMessage(msg) {
  if (msg.type === "AUTH_OK") {
    el("my-name").textContent = myName;
    setError("");
    showScreen("contacts-screen");
  } else if (msg.type === "AUTH_FAIL") {
    setError(msg.body);
    socket.close();
  } else if (msg.type === "USERS") {
    renderContacts(msg.body, myName);
  } else if (msg.type === "ERROR") {
    setError(msg.body);
  }
  // MSG, ACK, HISTORY_END, GROUP_INFO... come in the next steps
}

// ---------- Buttons ----------
el("login-btn").onclick = function () {
  connectAndSend("LOGIN");
};

el("register-btn").onclick = function () {
  connectAndSend("REGISTER");
};

el("logout-btn").onclick = function () {
  if (socket) {
    socket.onclose = null;  // avoid the "Disconnected" message
    socket.close();
  }
  showScreen("login-screen");
  setError("");
};