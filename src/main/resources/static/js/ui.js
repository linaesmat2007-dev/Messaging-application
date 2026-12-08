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
// Shows one screen and hides the others.
function showScreen(id) {
  var screens = document.querySelectorAll("#login-screen, #contacts-screen");
  for (var i = 0; i < screens.length; i++) {
    screens[i].classList.add("hidden");
  }
  document.getElementById(id).classList.remove("hidden");
}

// ---------- Contacts ----------
// usersText comes from the server's USERS message, e.g. "alice:1,bob:0"
// (1 = online, 0 = offline). myName is left out of the list.
function renderContacts(usersText, myName) {
  var list = document.getElementById("contact-list");
  list.innerHTML = "";

  var entries = usersText.split(",");
  for (var i = 0; i < entries.length; i++) {
    var parts = entries[i].split(":");
    var name = parts[0];
    var online = parts[1] === "1";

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

// ---------- TEMPORARY PREVIEW (keep the two lines below commented out) ----------
// showScreen("contacts-screen");
// renderContacts("rokia:1,lina:1,omar:0,sara:1,nour:0", "rokia");