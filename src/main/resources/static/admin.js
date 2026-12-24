(function () {
    "use strict";

    var adminPassword = sessionStorage.getItem("kelime_admin_pw") || "";
    var allWords = [];

    var toastTimer = null;
    function showToast(msg) {
        var el = document.getElementById("toast");
        el.textContent = msg;
        el.classList.remove("hidden");
        if (toastTimer) clearTimeout(toastTimer);
        toastTimer = setTimeout(function () {
            el.classList.add("hidden");
        }, 2800);
    }

    function todayIso() {
        var now = new Date();
        var y = now.getFullYear();
        var m = String(now.getMonth() + 1);
        if (m.length < 2) m = "0" + m;
        var d = String(now.getDate());
        if (d.length < 2) d = "0" + d;
        return y + "-" + m + "-" + d;
    }

    function apiFetch(url, options) {
        var opts = options || {};
        opts.headers = opts.headers || {};
        opts.headers["X-Admin-Password"] = adminPassword;
        if (opts.body && !opts.headers["Content-Type"]) {
            opts.headers["Content-Type"] = "application/json";
        }
        return fetch(url, opts).then(function (res) {
            if (res.status === 204) return null;
            return res.json().then(function (data) {
                if (!res.ok) {
                    throw new Error((data && data.error) || "İşlem başarısız (" + res.status + ")");
                }
                return data;
            });
        });
    }

    function showPanel() {
        document.getElementById("loginCard").classList.add("hidden");
        document.getElementById("adminPanel").classList.remove("hidden");
        document.getElementById("logoutBtn").classList.remove("hidden");
        document.getElementById("dateInput").value = todayIso();
        document.getElementById("bulkDateInput").value = todayIso();
        refreshData();
    }

    function showLogin() {
        adminPassword = "";
        sessionStorage.removeItem("kelime_admin_pw");
        document.getElementById("loginCard").classList.remove("hidden");
        document.getElementById("adminPanel").classList.add("hidden");
        document.getElementById("logoutBtn").classList.add("hidden");
    }

    function verifyAndLogin(pw) {
        adminPassword = pw;
        apiFetch("/api/admin/auth/verify", { method: "POST" })
            .then(function () {
                sessionStorage.setItem("kelime_admin_pw", pw);
                showPanel();
            })
            .catch(function (err) {
                adminPassword = "";
                showToast(err.message || "Şifre hatalı!");
            });
    }

    function refreshData() {
        var selectedDate = document.getElementById("dateFilterSelect").value;
        var wordsUrl = "/api/admin/words" + (selectedDate ? ("?date=" + encodeURIComponent(selectedDate)) : "");

        Promise.all([
            apiFetch("/api/admin/dates"),
            apiFetch(wordsUrl)
        ]).then(function (results) {
            renderDateFilter(results[0] || [], selectedDate);
            allWords = results[1] || [];
            renderWordList(allWords);
        }).catch(function (err) {
            showToast(err.message || "Veriler yüklenemedi.");
        });
    }

    function renderDateFilter(dates, currentSelected) {
        var select = document.getElementById("dateFilterSelect");
        select.innerHTML = '<option value="">Tüm Günler</option>';
        for (var i = 0; i < dates.length; i++) {
            var d = dates[i];
            var opt = document.createElement("option");
            opt.value = d.date;
            opt.textContent = d.date + (d.today ? " (Bugün)" : "") + " — " + d.count + " kelime";
            if (d.date === currentSelected) {
                opt.selected = true;
            }
            select.appendChild(opt);
        }
    }

    function escapeHtml(str) {
        if (!str) return "";
        return String(str)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;");
    }

    function renderWordList(words) {
        var list = document.getElementById("adminWordList");
        list.innerHTML = "";
        if (!words || words.length === 0) {
            list.innerHTML = '<div class="empty-box">Bu filtrede kelime yok.</div>';
            return;
        }

        for (var i = 0; i < words.length; i++) {
            (function (w) {
                var row = document.createElement("div");
                row.className = "word-row";
                var emojiPrefix = w.emoji ? (escapeHtml(w.emoji) + " ") : "";
                row.innerHTML =
                    '<div class="word-row-info">' +
                    '<div class="word-row-main">' + emojiPrefix + escapeHtml(w.english) + ' = ' + escapeHtml(w.turkish) + '</div>' +
                    '<div class="word-row-sub">📅 ' + escapeHtml(w.studyDate) + '</div>' +
                    '</div>' +
                    '<div class="word-row-actions">' +
                    '<button type="button" class="mini-btn mini-edit">Düzenle</button>' +
                    '<button type="button" class="mini-btn mini-delete">Sil</button>' +
                    '</div>';

                row.querySelector(".mini-edit").addEventListener("click", function () {
                    startEdit(w);
                });
                row.querySelector(".mini-delete").addEventListener("click", function () {
                    deleteWord(w);
                });
                list.appendChild(row);
            })(words[i]);
        }
    }

    function startEdit(word) {
        document.getElementById("editWordId").value = word.id;
        document.getElementById("englishInput").value = word.english;
        document.getElementById("turkishInput").value = word.turkish;
        document.getElementById("emojiInput").value = word.emoji || "";
        document.getElementById("dateInput").value = word.studyDate;
        document.getElementById("formTitle").textContent = "✏️ Kelimeyi Düzenle";
        document.getElementById("saveWordBtn").textContent = "Güncelle";
        document.getElementById("cancelEditBtn").classList.remove("hidden");
        window.scrollTo({ top: 0, behavior: "smooth" });
    }

    function resetEditForm() {
        document.getElementById("editWordId").value = "";
        document.getElementById("englishInput").value = "";
        document.getElementById("turkishInput").value = "";
        document.getElementById("emojiInput").value = "";
        document.getElementById("formTitle").textContent = "➕ Yeni Kelime Ekle";
        document.getElementById("saveWordBtn").textContent = "Kaydet";
        document.getElementById("cancelEditBtn").classList.add("hidden");
    }

    function deleteWord(word) {
        if (!confirm('"' + word.english + '" kelimesini silmek istiyor musunuz?')) {
            return;
        }
        apiFetch("/api/admin/words/" + word.id, { method: "DELETE" })
            .then(function () {
                showToast("Kelime silindi.");
                refreshData();
            })
            .catch(function (err) {
                showToast(err.message);
            });
    }

    // --- Event Listeners ---
    document.getElementById("loginForm").addEventListener("submit", function (e) {
        e.preventDefault();
        var pw = document.getElementById("adminPasswordInput").value;
        verifyAndLogin(pw);
    });

    document.getElementById("logoutBtn").addEventListener("click", showLogin);
    document.getElementById("cancelEditBtn").addEventListener("click", resetEditForm);

    document.getElementById("wordForm").addEventListener("submit", function (e) {
        e.preventDefault();
        var id = document.getElementById("editWordId").value;
        var payload = {
            english: document.getElementById("englishInput").value.trim(),
            turkish: document.getElementById("turkishInput").value.trim(),
            emoji: document.getElementById("emojiInput").value.trim(),
            studyDate: document.getElementById("dateInput").value
        };

        var req = id
            ? apiFetch("/api/admin/words/" + id, { method: "PUT", body: JSON.stringify(payload) })
            : apiFetch("/api/admin/words", { method: "POST", body: JSON.stringify(payload) });

        req.then(function () {
            showToast(id ? "Kelime güncellendi!" : "Kelime eklendi!");
            resetEditForm();
            refreshData();
        }).catch(function (err) {
            showToast(err.message);
        });
    });

    document.getElementById("bulkForm").addEventListener("submit", function (e) {
        e.preventDefault();
        var payload = {
            text: document.getElementById("bulkText").value,
            startDate: document.getElementById("bulkDateInput").value,
            autoSplitByDay: document.getElementById("autoSplitCheckbox").checked
        };
        apiFetch("/api/admin/words/bulk", { method: "POST", body: JSON.stringify(payload) })
            .then(function (res) {
                showToast((res.addedCount || 0) + " kelime eklendi!");
                document.getElementById("bulkText").value = "";
                refreshData();
            })
            .catch(function (err) {
                showToast(err.message);
            });
    });

    document.getElementById("dateFilterSelect").addEventListener("change", refreshData);

    // Auto-login if password already saved in sessionStorage
    if (adminPassword) {
        verifyAndLogin(adminPassword);
    }
})();
