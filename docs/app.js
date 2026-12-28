(function () {
  var root = document.documentElement;
  var toggle = document.getElementById("theme-toggle");
  var saved = null;
  try {
    saved = localStorage.getItem("pill-reminder-theme");
  } catch (e) {}
  if (saved === "light" || saved === "dark") {
    root.setAttribute("data-theme", saved);
  }
  if (toggle) {
    toggle.addEventListener("click", function () {
      var next = root.getAttribute("data-theme") === "light" ? "dark" : "light";
      root.setAttribute("data-theme", next);
      try {
        localStorage.setItem("pill-reminder-theme", next);
      } catch (e) {}
    });
  }

  var tabs = document.querySelectorAll(".preview-tab");
  var preview = document.getElementById("preview-image");
  if (tabs.length && preview) {
    tabs.forEach(function (tab) {
      tab.addEventListener("click", function () {
        tabs.forEach(function (t) {
          t.classList.remove("active");
          t.setAttribute("aria-selected", "false");
        });
        tab.classList.add("active");
        tab.setAttribute("aria-selected", "true");
        preview.src = tab.getAttribute("data-src");
        preview.alt = tab.getAttribute("data-alt") || "App screenshot";
      });
    });
  }
})();
