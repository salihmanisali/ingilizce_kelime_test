(function () {
    "use strict";

    var adminPassword = sessionStorage.getItem("kelime_admin_pw") || "";
    var allPacks = [];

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

    function escapeHtml(str) {
        if (!str) return "";
        return String(str)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;");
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
        var selectedFilter = document.getElementById("packFilterSelect").value;
        var wordsUrl = "/api/admin/words" + (selectedFilter ? ("?packId=" + encodeURIComponent(selectedFilter)) : "");

        Promise.all([
            apiFetch("/api/admin/packs"),
            apiFetch(wordsUrl)
        ]).then(function (results) {
            allPacks = results[0] || [];
            renderPackSelects(selectedFilter);
            renderPackList(allPacks);
            renderWordList(results[1] || []);
        }).catch(function (err) {
            showToast(err.message || "Veriler yüklenemedi.");
        });
    }

    function renderPackSelects(currentFilter) {
        var wordSel = document.getElementById("wordPackSelect");
        var bulkSel = document.getElementById("bulkPackSelect");
        var filterSel = document.getElementById("packFilterSelect");

        var prevWordPack = wordSel.value;
        var prevBulkPack = bulkSel.value;

        wordSel.innerHTML = "";
        bulkSel.innerHTML = "";
        filterSel.innerHTML = '<option value="">Tüm Paketler</option>';

        for (var i = 0; i < allPacks.length; i++) {
            var p = allPacks[i];
            var label = (p.emoji ? p.emoji + " " : "") + p.name + " (" + p.wordCount + " kelime)";

            var opt1 = document.createElement("option");
            opt1.value = p.id;
            opt1.textContent = label;
            if (String(p.id) === prevWordPack) opt1.selected = true;
            wordSel.appendChild(opt1);

            var opt2 = document.createElement("option");
            opt2.value = p.id;
            opt2.textContent = label;
            if (String(p.id) === prevBulkPack) opt2.selected = true;
            bulkSel.appendChild(opt2);

            var opt3 = document.createElement("option");
            opt3.value = p.id;
            opt3.textContent = label;
            if (String(p.id) === currentFilter) opt3.selected = true;
            filterSel.appendChild(opt3);
        }
    }

    function renderPackList(packs) {
        var list = document.getElementById("adminPackList");
        list.innerHTML = "";
        if (!packs.length) {
            list.innerHTML = '<div class="empty-box">Henüz paket yok.</div>';
            return;
        }

        for (var i = 0; i < packs.length; i++) {
            (function (p) {
                var row = document.createElement("div");
                row.className = "word-row";
                row.innerHTML =
                    '<div class="word-row-info">' +
                    '<div class="word-row-main">' + escapeHtml(p.emoji || "📦") + ' ' + escapeHtml(p.name) + '</div>' +
                    '<div class="word-row-sub">' + p.wordCount + ' kelime • Sıra: ' + p.displayOrder + '</div>' +
                    '</div>' +
                    '<div class="word-row-actions">' +
                    '<button type="button" class="mini-btn mini-edit">Düzenle</button>' +
                    '<button type="button" class="mini-btn mini-delete">Sil</button>' +
                    '</div>';

                row.querySelector(".mini-edit").addEventListener("click", function () {
                    startPackEdit(p);
                });
                row.querySelector(".mini-delete").addEventListener("click", function () {
                    deletePack(p);
                });
                list.appendChild(row);
            })(packs[i]);
        }
    }

    function startPackEdit(pack) {
        document.getElementById("editPackId").value = pack.id;
        document.getElementById("packNameInput").value = pack.name;
        document.getElementById("packEmojiInput").value = pack.emoji || "";
        document.getElementById("packOrderInput").value = pack.displayOrder;
        document.getElementById("packFormTitle").textContent = "✏️ Paketi Düzenle";
        document.getElementById("savePackBtn").textContent = "Güncelle";
        document.getElementById("cancelPackEditBtn").classList.remove("hidden");
    }

    function resetPackForm() {
        document.getElementById("editPackId").value = "";
        document.getElementById("packNameInput").value = "";
        document.getElementById("packEmojiInput").value = "";
        document.getElementById("packOrderInput").value = "";
        document.getElementById("packFormTitle").textContent = "📦 Yeni Paket Oluştur";
        document.getElementById("savePackBtn").textContent = "Paket Ekle";
        document.getElementById("cancelPackEditBtn").classList.add("hidden");
    }

    function deletePack(pack) {
        if (!confirm('"' + pack.name + '" paketini ve içindeki ' + pack.wordCount + ' kelimeyi silmek istiyor musunuz?')) {
            return;
        }
        apiFetch("/api/admin/packs/" + pack.id, { method: "DELETE" })
            .then(function () {
                showToast("Paket silindi.");
                refreshData();
            })
            .catch(function (err) {
                showToast(err.message);
            });
    }

    function renderWordList(words) {
        var list = document.getElementById("adminWordList");
        list.innerHTML = "";
        if (!words.length) {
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
                    '<div class="word-row-sub">📦 ' + escapeHtml(w.packName) + '</div>' +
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
        document.getElementById("wordPackSelect").value = word.packId;
        document.getElementById("englishInput").value = word.english;
        document.getElementById("turkishInput").value = word.turkish;
        document.getElementById("emojiInput").value = word.emoji || "";
        document.getElementById("formTitle").textContent = "✏️ Kelimeyi Düzenle";
        document.getElementById("saveWordBtn").textContent = "Güncelle";
        document.getElementById("cancelEditBtn").classList.remove("hidden");
        document.getElementById("wordForm").scrollIntoView({ behavior: "smooth" });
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
        verifyAndLogin(document.getElementById("adminPasswordInput").value);
    });

    document.getElementById("logoutBtn").addEventListener("click", showLogin);
    document.getElementById("cancelPackEditBtn").addEventListener("click", resetPackForm);
    document.getElementById("cancelEditBtn").addEventListener("click", resetEditForm);

    document.getElementById("evictCacheBtn").addEventListener("click", function () {
        apiFetch("/api/admin/cache/evict", { method: "POST" })
            .then(function (res) {
                showToast(res.message || "Önbellek temizlendi!");
                refreshData();
            })
            .catch(function (err) {
                showToast(err.message);
            });
    });

    document.getElementById("packForm").addEventListener("submit", function (e) {
        e.preventDefault();
        var id = document.getElementById("editPackId").value;
        var orderRaw = document.getElementById("packOrderInput").value;
        var payload = {
            name: document.getElementById("packNameInput").value.trim(),
            emoji: document.getElementById("packEmojiInput").value.trim(),
            displayOrder: orderRaw ? parseInt(orderRaw, 10) : null
        };

        var req = id
            ? apiFetch("/api/admin/packs/" + id, { method: "PUT", body: JSON.stringify(payload) })
            : apiFetch("/api/admin/packs", { method: "POST", body: JSON.stringify(payload) });

        req.then(function () {
            showToast(id ? "Paket güncellendi!" : "Paket oluşturuldu!");
            resetPackForm();
            refreshData();
        }).catch(function (err) {
            showToast(err.message);
        });
    });

    document.getElementById("wordForm").addEventListener("submit", function (e) {
        e.preventDefault();
        var id = document.getElementById("editWordId").value;
        var payload = {
            packId: parseInt(document.getElementById("wordPackSelect").value, 10),
            english: document.getElementById("englishInput").value.trim(),
            turkish: document.getElementById("turkishInput").value.trim(),
            emoji: document.getElementById("emojiInput").value.trim()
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
            packId: parseInt(document.getElementById("bulkPackSelect").value, 10),
            text: document.getElementById("bulkText").value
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

    document.getElementById("packFilterSelect").addEventListener("change", refreshData);

    if (adminPassword) {
        verifyAndLogin(adminPassword);
    }
})();
