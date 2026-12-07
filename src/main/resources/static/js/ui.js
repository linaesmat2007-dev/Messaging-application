// Member 4: UI logic

// ---------- Falling snow (decoration only) ----------
function createSnow(count) {
  var box = document.createElement("div");
  box.id = "snow";

  for (var i = 0; i < count; i++) {
    var flake = document.createElement("span");
    var size = 4 + Math.random() * 5;             // 3 to 8 px

    flake.className = "flake";
    flake.style.width = size + "px";
    flake.style.height = size + "px";
    flake.style.left = Math.random() * 100 + "%";  // random position across the screen
    flake.style.animationDuration = 6 + Math.random() * 8 + "s";   // 6 to 14 seconds
    flake.style.animationDelay = "-" + Math.random() * 14 + "s";   // negative = already falling at start
    flake.style.setProperty("--drift", (Math.random() * 80 - 40) + "px");  // sideways sway

    box.appendChild(flake);
  }

  document.body.appendChild(box);
}

createSnow(45);