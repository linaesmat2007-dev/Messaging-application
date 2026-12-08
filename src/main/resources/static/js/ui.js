// Member 4: UI logic

// ---------- Falling snow (decoration only) ----------
function createSnow(count) {
  var box = document.createElement("div");
  box.id = "snow";

  for (var i = 0; i < count; i++) {
    var flake = document.createElement("span");
    var size = 3 + Math.random() * 5;

    flake.className = "flake";
    flake.style.width = size + "px";
    flake.style.height = size + "px";
    flake.style.left = Math.random() * 100 + "%";
    flake.style.animationDuration = 6 + Math.random() * 8 + "s";
    flake.style.animationDelay = "-" + Math.random() * 14 + "s";
    flake.style.setProperty("--drift", (Math.random() * 80 - 40) + "px");

    box.appendChild(flake);
  }

  document.body.appendChild(box);
}

createSnow(45);

// ---------- Screens ----------
function showScreen(id) {
  var screens = document.querySelectorAll(
    "#login-screen, #contacts-screen, #chat-screen, #group-screen"
  );

  for (var i = 0; i < screens.length; i++) {
    screens[i].classList.add("hidden");
  }

  document.getElementById(id).classList.remove("hidden");
}

// ---------- Contacts ----------
var onlineUsers = {};

function renderContacts(usersText, myName) {
  var list = document.getElementById("contact-list");
  list.innerHTML = "";

  var entries = usersText.split(",");

  for (var i = 0; i < entries.length; i++) {
    var parts = entries[i].split(":");
    var name = parts[0];
    var online = parts[1] === "1";

    onlineUsers[name] = online;

    if (name === "" || name === myName) {
      continue;
    }

    var item = document.createElement("li");
    item.className = "contact";
    item.setAttribute("data-name", name);

    var avatar = document.createElement("div");
    avatar.className = "avatar";
    avatar.textContent = name.charAt(0);

    var label = document.createElement("span");
    label.className = "contact-name";
    label.textContent = name;

    var dot = document.createElement("span");
    dot.className = online ? "dot online" : "dot";

    item.appendChild(avatar);
    item.appendChild(label);
    item.appendChild(dot);
    list.appendChild(item);
  }
}

// ---------- Chats ----------
var chats = {};
var seenIds = {};
var currentChat = "";

function addMessage(chatName, id, from, body, status) {
  if (seenIds[id]) {
    return false;
  }

  seenIds[id] = true;

  if (!chats[chatName]) {
    chats[chatName] = [];
  }

  chats[chatName].push({
    id: id,
    from: from,
    body: body,
    status: status || "pending"
  });

  if (chatName === currentChat) {
    renderMessages();
  }

  return true;
}

// Status order prevents a message from going backwards.
// pending < delivered < read
function setStatus(id, status) {
  var rank = {
    pending: 0,
    delivered: 1,
    read: 2
  };

  if (rank[status] === undefined) {
    return;
  }

  for (var name in chats) {
    for (var i = 0; i < chats[name].length; i++) {
      var message = chats[name][i];

      if (message.id === id) {
        var oldRank = rank[message.status];

        if (oldRank === undefined || rank[status] > oldRank) {
          message.status = status;
        }
      }
    }
  }

  renderMessages();
}

// Called when an incoming message is visible in the open conversation.
function markIncomingMessageAsRead(id, chatName) {
  // Not read if it is another chat, or the phone is locked / the tab is in the background.
  if (chatName !== currentChat || document.hidden) {
    return;
  }

  if (typeof sendReadReceipt === "function") {
    sendReadReceipt(id);
  }
}

// Draws all messages of the open chat.
function renderMessages() {
  var box = document.getElementById("messages");
  box.innerHTML = "";

  var list = chats[currentChat] || [];
  var isGroup = currentChat.charAt(0) === "#";

  for (var i = 0; i < list.length; i++) {
    var m = list[i];
    var mine = (m.from === myName);

    var bubble = document.createElement("div");
    bubble.className = mine ? "bubble mine" : "bubble theirs";

    if (!mine && isGroup) {
      var who = document.createElement("div");
      who.className = "sender";
      who.textContent = m.from;
      bubble.appendChild(who);
    }

    bubble.appendChild(document.createTextNode(m.body));

    if (mine) {
      var tick = document.createElement("span");
      tick.className = "tick";

      if (m.status === "read") {
        tick.classList.add("read");
        tick.textContent = "\u2713\u2713";
      } else if (m.status === "delivered") {
        tick.classList.add("delivered");
        tick.textContent = "\u2713";
      } else {
        tick.classList.add("pending");
        tick.textContent = "\u231B";
      }

      bubble.appendChild(tick);
    }

    box.appendChild(bubble);
  }

  box.scrollTop = box.scrollHeight;
}

// Opens the conversation with one person or group.
function openChat(name) {
  currentChat = name;
  document.getElementById("chat-title").textContent = name;

  renderMessages();
  showScreen("chat-screen");

  // Opening a direct conversation marks its received messages as read.
  if (name.charAt(0) !== "#" && typeof sendReadReceipt === "function") {
    var list = chats[name] || [];

    for (var i = 0; i < list.length; i++) {
      if (list[i].from !== myName) {
        sendReadReceipt(list[i].id);
      }
    }
  }
}

// Clicking a contact (or group) opens its chat.
document.getElementById("contact-list").onclick = function (event) {
  var item = event.target.closest(".contact");

  if (item) {
    openChat(item.getAttribute("data-name"));
  }
};

// Back arrow returns to the contact list.
document.getElementById("back-btn").onclick = function () {
  currentChat = "";
  showScreen("contacts-screen");
};

// ---------- Groups ----------
var groups = {};

function addGroup(name, members) {
  groups[name] = members;
  renderGroups();
}

function renderGroups() {
  var list = document.getElementById("contact-list");

  var old = list.querySelectorAll(".contact.group");

  for (var i = 0; i < old.length; i++) {
    old[i].remove();
  }

  for (var name in groups) {
    var item = document.createElement("li");
    item.className = "contact group";
    item.setAttribute("data-name", name);

    var avatar = document.createElement("div");
    avatar.className = "avatar";
    avatar.textContent = "#";

    var label = document.createElement("span");
    label.className = "contact-name";
    label.textContent = name;

    item.appendChild(avatar);
    item.appendChild(label);
    list.appendChild(item);
  }
}

// Opens the New group screen with one checkbox per person.
function openGroupForm() {
  document.getElementById("group-name").value = "";
  document.getElementById("group-error").textContent = "";

  var box = document.getElementById("member-list");
  box.innerHTML = "";

  var contacts = document.querySelectorAll("#contact-list .contact");

  for (var i = 0; i < contacts.length; i++) {
    var name = contacts[i].getAttribute("data-name");

    if (name.charAt(0) === "#") {
      continue;
    }

    var row = document.createElement("label");
    row.className = "member";

    var check = document.createElement("input");
    check.type = "checkbox";
    check.value = name;

    var text = document.createElement("span");
    text.textContent = name;

    row.appendChild(check);
    row.appendChild(text);
    box.appendChild(row);
  }

  showScreen("group-screen");
}

// Returns the names of the ticked people.
function getSelectedMembers() {
  var ticked = document.querySelectorAll("#member-list input:checked");
  var names = [];

  for (var i = 0; i < ticked.length; i++) {
    names.push(ticked[i].value);
  }

  return names;
}

document.getElementById("new-group-btn").onclick = openGroupForm;

document.getElementById("group-back-btn").onclick = function () {
  showScreen("contacts-screen");
};