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
    renderGroups();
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
    // If we were already on the login screen, there is nothing to do
    if (!el("login-screen").classList.contains("hidden")) {
      return;
    }
    showScreen("login-screen");
    setError("Disconnected from the server");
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
    renderGroups();
  } else if (msg.type === "ERROR") {
    setError(msg.body);
  } else if (msg.type === "GROUP_INFO") {
    addGroup(msg.to, msg.body.split(","));
  } else if (msg.type === "MSG") {
    var chat = msg.to.charAt(0) === "#" ? msg.to : (msg.from === myName ? msg.to : msg.from);
    addMessage(chat, msg.id, msg.from, msg.body, "sent");
    if (msg.seq > lastSeq) {
      lastSeq = msg.seq;
    }
  } else if (msg.type === "ACK") {
    setStatus(msg.id, "sent");
  }
  // HISTORY_END comes in the next step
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

// ---------- Sending a chat message ----------
function sendChat() {
  var input = el("msg-input");
  var text = input.value.trim();

  if (text === "" || currentChat === "") {
    return;
  }

  var chatName = currentChat;
  var msg = makeMessage("MSG", chatName, text);

  addMessage(chatName, msg.id, myName, text, "pending");  // shows with the waiting mark
  input.value = "";

  if (location.protocol === "file:") {
    // DEMO MODE (no server): pretend the server confirmed, then replied
    setTimeout(function () {
      setStatus(msg.id, "sent");
    }, 600);
    setTimeout(function () {
      addMessage(chatName, newId(), chatName, "Got it! (demo reply)", "sent");
    }, 1500);
    return;
  }

  try {
    sendMsg(msg);
  } catch (e) {
    setError(e.message);
  }
}

el("send-btn").onclick = sendChat;

el("msg-input").onkeydown = function (event) {
  if (event.key === "Enter") {
    sendChat();
  }
};

// ---------- Creating a group ----------
el("create-group-btn").onclick = function () {
  var name = el("group-name").value.trim();
  var members = getSelectedMembers();
  var errorBox = el("group-error");

  if (!/^[A-Za-z0-9_.]{1,20}$/.test(name)) {
    errorBox.textContent = "Group name: 1-20 characters, letters, numbers, _ or .";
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
    // DEMO MODE (no server): create the group locally
    addGroup(groupName, members.concat([myName]));
  } else {
    // The server answers with GROUP_INFO, which adds the group to the list
    try {
      sendMsg(makeMessage("GROUP_CREATE", groupName, members.join(",")));
    } catch (e) {
      errorBox.textContent = e.message;
      return;
    }
  }

  showScreen("contacts-screen");
};