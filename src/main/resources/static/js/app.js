
// Member 4: app logic

var socket = null;
var myName = "";
var protocolName = "";
var lastSeq = 0;

function el(id) {
  return document.getElementById(id);
}

function setError(text) {
  el("login-error").textContent = text;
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
    console.log("Connected using protocol:", protocolName);

    var msg = makeMessage(type, "", pass);
    msg.seq = lastSeq;

    try {
      sendMsg(msg);
    } catch (e) {
      console.error("Send error:", e);
      setError(e.message);
      socket.close();
    }
  };

  socket.onmessage = function (event) {
    console.log("Received:", event.data);

    var msg;

    try {
      msg = decodeMsg(event.data);
    } catch (e) {
      console.error("Decode error:", e);
      setError("Bad message from server: " + e.message);
      return;
    }

    handleServerMessage(msg);
  };

  socket.onerror = function (event) {
    console.error("WebSocket error:", event);
    setError("Cannot connect to the server");
  };

  socket.onclose = function (event) {
    console.log("WebSocket closed:", event.code, event.reason);

    if (!el("login-screen").classList.contains("hidden")) {
      return;
    }

    showScreen("login-screen");
    setError("Disconnected from the server");
  };
}

function handleServerMessage(msg) {
  console.log("Handling:", msg.type, msg);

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
    var chat = msg.to.charAt(0) === "#"
      ? msg.to
      : (msg.from === myName ? msg.to : msg.from);

    addMessage(chat, msg.id, msg.from, msg.body, "sent");

    if (msg.seq > lastSeq) {
      lastSeq = msg.seq;
    }

  } else if (msg.type === "ACK") {
    setStatus(msg.id, "sent");

  } else if (msg.type === "HISTORY_END") {
    console.log("History loaded:", msg.body);
  }
}

el("login-btn").onclick = function () {
  connectAndSend("LOGIN");
};

el("register-btn").onclick = function () {
  connectAndSend("REGISTER");
};

el("logout-btn").onclick = function () {
  if (socket) {
    socket.onclose = null;
    socket.close();
  }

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

  if (location.protocol === "file:") {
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
    console.error("Chat send error:", e);
    setError(e.message);
  }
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
    addGroup(groupName, members.concat([myName]));
  } else {
    try {
      sendMsg(makeMessage("GROUP_CREATE", groupName, members.join(",")));
    } catch (e) {
      errorBox.textContent = e.message;
      return;
    }
  }

  showScreen("contacts-screen");
};
