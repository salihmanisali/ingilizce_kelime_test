(function () {
    "use strict";

    // --- State ---
    var state = {
        direction: localStorage.getItem("kelime_dir") || "en-tr", // 'en-tr' | 'tr-en'
        mode: localStorage.getItem("kelime_mode") || "cards",     // 'cards' | 'quiz'
        autoSpeak: localStorage.getItem("kelime_autospeak") !== "false",
        dates: [],
        todayDate: null,
        sessionKey: null,
        sessionTitle: "",
        originalWords: [],
        queue: [],
        distractorPool: [],
        learnedCount: 0,
        quizCorrectFirstTry: 0,
        quizHadWrongOnCurrent: false,
        quizLocked: false,
        currentWord: null,
        revealed: false
    };

    // --- Speech Synthesis (Android / Redmi 8 compatible) ---
    var ttsSupported = "speechSynthesis" in window && typeof SpeechSynthesisUtterance !== "undefined";
    var cachedVoices = [];

    function loadVoices() {
        if (!ttsSupported) return;
        cachedVoices = window.speechSynthesis.getVoices() || [];
    }

    if (ttsSupported) {
        loadVoices();
        if (typeof window.speechSynthesis.onvoiceschanged !== "undefined") {
            window.speechSynthesis.onvoiceschanged = loadVoices;
        }
    }

    function pickVoice(langPrefix) {
        if (!cachedVoices.length) {
            loadVoices();
        }
        var prefix = langPrefix.toLowerCase();
        var exact = null;
        var partial = null;
        for (var i = 0; i < cachedVoices.length; i++) {
            var v = cachedVoices[i];
            var vLang = (v.lang || "").toLowerCase().replace("_", "-");
            if (vLang === prefix) {
                exact = v;
                break;
            }
            if (!partial && vLang.indexOf(prefix.split("-")[0]) === 0) {
                partial = v;
            }
        }
        return exact || partial;
    }

    function speakText(text, lang, rate) {
        if (!ttsSupported || !text) return;
        try {
            window.speechSynthesis.cancel();
            var utter = new SpeechSynthesisUtterance(text);
            utter.lang = lang;
            utter.rate = rate || 0.85;
            utter.pitch = 1.0;
            var voice = pickVoice(lang);
            if (voice) {
                utter.voice = voice;
            }
            window.speechSynthesis.speak(utter);
        } catch (e) {
            // Ignore speech errors on restricted devices
        }
    }

    // --- Completed days tracking in localStorage ---
    function getCompletedDays() {
        try {
            return JSON.parse(localStorage.getItem("kelime_completed") || "{}");
        } catch (e) {
            return {};
        }
    }

    function markDayCompleted(key) {
        if (!key) return;
        var map = getCompletedDays();
        map[key] = true;
        try {
            localStorage.setItem("kelime_completed", JSON.stringify(map));
        } catch (e) {
            // ignore storage quota
        }
    }

    // --- Toast helper ---
    var toastTimer = null;
    function showToast(msg) {
        var el = document.getElementById("toast");
        el.textContent = msg;
        el.classList.remove("hidden");
        if (toastTimer) clearTimeout(toastTimer);
        toastTimer = setTimeout(function () {
            el.classList.add("hidden");
        }, 2500);
    }

    // --- Date formatting in Turkish ---
    var MONTHS_TR = [
        "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
        "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık"
    ];

    function formatTurkishDate(isoDate) {
        if (!isoDate) return "";
        var parts = isoDate.split("-");
        if (parts.length !== 3) return isoDate;
        var year = parts[0];
        var monthIdx = parseInt(parts[1], 10) - 1;
        var day = parseInt(parts[2], 10);
        return day + " " + (MONTHS_TR[monthIdx] || parts[1]) + " " + year;
    }

    // --- View switching ---
    function showView(viewId) {
        document.getElementById("homeView").classList.add("hidden");
        document.getElementById("studyView").classList.add("hidden");
        document.getElementById("doneView").classList.add("hidden");
        document.getElementById(viewId).classList.remove("hidden");
    }

    // --- API Calls ---
    function fetchJson(url) {
        return fetch(url).then(function (res) {
            if (!res.ok) {
                throw new Error("Sunucu hatası (" + res.status + ")");
            }
            return res.json();
        });
    }

    function loadHomeData() {
        fetchJson("/api/words/dates")
            .then(function (dates) {
                state.dates = dates || [];
                renderHome();
            })
            .catch(function () {
                document.getElementById("todaySubtitle").textContent = "Sunucuya bağlanılamadı.";
                document.getElementById("previousDaysList").innerHTML =
                    '<div class="empty-box">Kelimeler yüklenemedi. İnternet bağlantısını kontrol edin.</div>';
            });
    }

    function renderHome() {
        var completed = getCompletedDays();
        var todayEntry = null;
        var previousEntries = [];

        for (var i = 0; i < state.dates.length; i++) {
            if (state.dates[i].today) {
                todayEntry = state.dates[i];
            } else {
                previousEntries.push(state.dates[i]);
            }
        }

        var todaySubtitle = document.getElementById("todaySubtitle");
        var startTodayBtn = document.getElementById("startTodayBtn");
        var todayBadge = document.getElementById("todayBadge");

        if (todayEntry && todayEntry.count > 0) {
            state.todayDate = todayEntry.date;
            var star = completed[todayEntry.date] ? " ⭐ Tamamlandı!" : "";
            todayBadge.textContent = formatTurkishDate(todayEntry.date);
            todaySubtitle.textContent = todayEntry.count + " kelime seni bekliyor!" + star;
            startTodayBtn.disabled = false;
            startTodayBtn.textContent = completed[todayEntry.date] ? "🔁 Bugünü Tekrar Çalış" : "🚀 Çalışmaya Başla";
        } else {
            state.todayDate = null;
            todayBadge.textContent = "BUGÜN";
            todaySubtitle.textContent = "Bugün için henüz kelime eklenmemiş. Önceki günlerden çalışabilirsin!";
            startTodayBtn.disabled = true;
            startTodayBtn.textContent = "Bugün Kelime Yok";
        }

        var listEl = document.getElementById("previousDaysList");
        listEl.innerHTML = "";

        if (previousEntries.length === 0) {
            listEl.innerHTML = '<div class="empty-box">Henüz önceki günlere ait kelime yok.</div>';
            return;
        }

        for (var j = 0; j < previousEntries.length; j++) {
            (function (entry) {
                var btn = document.createElement("button");
                btn.type = "button";
                btn.className = "day-item";
                var doneStar = completed[entry.date] ? "⭐" : "▶️";
                btn.innerHTML =
                    '<div>' +
                    '<div class="day-name">' + formatTurkishDate(entry.date) + '</div>' +
                    '<div class="day-meta">' + entry.count + ' kelime</div>' +
                    '</div>' +
                    '<div class="day-right">' + doneStar + '</div>';
                btn.addEventListener("click", function () {
                    startDaySession(entry.date, formatTurkishDate(entry.date));
                });
                listEl.appendChild(btn);
            })(previousEntries[j]);
        }
    }

    // --- Start Study Sessions ---
    function startDaySession(isoDate, title) {
        fetchJson("/api/words/date/" + encodeURIComponent(isoDate))
            .then(function (words) {
                if (!words || words.length === 0) {
                    showToast("Bu gün için kelime bulunamadı.");
                    return;
                }
                beginSession(isoDate, title, words);
            })
            .catch(function () {
                showToast("Kelimeler yüklenemedi.");
            });
    }

    function startReviewSession() {
        fetchJson("/api/words/review?limit=10")
            .then(function (words) {
                if (!words || words.length === 0) {
                    showToast("Henüz hiç kelime eklenmemiş.");
                    return;
                }
                beginSession("review", "Karışık Tekrar", words);
            })
            .catch(function () {
                showToast("Tekrar kelimeleri yüklenemedi.");
            });
    }

    function beginSession(key, title, words) {
        state.sessionKey = key;
        state.sessionTitle = title;
        state.originalWords = words.slice();
        state.queue = words.slice();
        state.learnedCount = 0;
        state.quizCorrectFirstTry = 0;
        state.distractorPool = words.slice();

        // If fewer than 4 words in this day, fetch extra distractors for Quiz mode
        if (words.length < 4) {
            fetchJson("/api/words/review?limit=12")
                .then(function (extra) {
                    if (extra && extra.length > words.length) {
                        state.distractorPool = extra;
                    }
                    if (state.mode === "quiz") {
                        renderCurrentWord();
                    }
                })
                .catch(function () {});
        }

        document.getElementById("studyTitle").textContent = title;
        showView("studyView");
        nextWord();
    }

    function getPromptAndAnswer(word) {
        if (state.direction === "en-tr") {
            return {
                promptText: word.english,
                promptLang: "en-US",
                promptLabel: "İNGİLİZCE",
                answerText: word.turkish,
                answerLang: "tr-TR",
                answerLabel: "TÜRKÇE"
            };
        }
        return {
            promptText: word.turkish,
            promptLang: "tr-TR",
            promptLabel: "TÜRKÇE",
            answerText: word.english,
            answerLang: "en-US",
            answerLabel: "İNGİLİZCE"
        };
    }

    function updateProgress() {
        var total = state.originalWords.length;
        var currentStep = Math.min(state.learnedCount + 1, total);
        document.getElementById("progressText").textContent = currentStep + " / " + total;
        var pct = total > 0 ? Math.round((state.learnedCount / total) * 100) : 0;
        document.getElementById("progressBar").style.width = pct + "%";
    }

    function nextWord() {
        if (state.queue.length === 0) {
            finishSession();
            return;
        }
        state.currentWord = state.queue[0];
        state.revealed = false;
        state.quizHadWrongOnCurrent = false;
        state.quizLocked = false;
        updateProgress();
        renderCurrentWord();
    }

    function renderCurrentWord() {
        if (!state.currentWord) return;
        var pa = getPromptAndAnswer(state.currentWord);
        var emoji = state.currentWord.emoji || "📘";

        if (state.mode === "cards") {
            document.getElementById("cardModeArea").classList.remove("hidden");
            document.getElementById("quizModeArea").classList.add("hidden");

            document.getElementById("cardEmoji").textContent = emoji;
            document.getElementById("questionLangTag").textContent = pa.promptLabel;
            document.getElementById("questionWord").textContent = pa.promptText;
            document.getElementById("answerLangTag").textContent = pa.answerLabel;
            document.getElementById("answerWord").textContent = pa.answerText;

            var answerBox = document.getElementById("answerBox");
            var revealBtn = document.getElementById("revealBtn");
            var judgeButtons = document.getElementById("judgeButtons");

            if (state.revealed) {
                answerBox.classList.remove("hidden");
                revealBtn.classList.add("hidden");
                judgeButtons.classList.remove("hidden");
            } else {
                answerBox.classList.add("hidden");
                revealBtn.classList.remove("hidden");
                judgeButtons.classList.add("hidden");
            }

            if (state.autoSpeak && !state.revealed) {
                speakText(pa.promptText, pa.promptLang, 0.85);
            }
        } else {
            document.getElementById("cardModeArea").classList.add("hidden");
            document.getElementById("quizModeArea").classList.remove("hidden");

            document.getElementById("quizEmoji").textContent = emoji;
            document.getElementById("quizLangTag").textContent = pa.promptLabel;
            document.getElementById("quizWord").textContent = pa.promptText;

            renderQuizOptions(state.currentWord, pa);

            if (state.autoSpeak) {
                speakText(pa.promptText, pa.promptLang, 0.85);
            }
        }
    }

    function revealCard() {
        if (state.revealed || !state.currentWord) return;
        state.revealed = true;
        document.getElementById("answerBox").classList.remove("hidden");
        document.getElementById("revealBtn").classList.add("hidden");
        document.getElementById("judgeButtons").classList.remove("hidden");

        var pa = getPromptAndAnswer(state.currentWord);
        if (state.autoSpeak) {
            speakText(pa.answerText, pa.answerLang, 0.85);
        }
    }

    function markKnew() {
        state.queue.shift();
        state.learnedCount++;
        nextWord();
    }

    function markRetry() {
        var word = state.queue.shift();
        state.queue.push(word);
        showToast("Bu kelimeyi birazdan tekrar soracağım!");
        nextWord();
    }

    // --- Quiz Mode ---
    function shuffleArray(arr) {
        var copy = arr.slice();
        for (var i = copy.length - 1; i > 0; i--) {
            var j = Math.floor(Math.random() * (i + 1));
            var tmp = copy[i];
            copy[i] = copy[j];
            copy[j] = tmp;
        }
        return copy;
    }

    function renderQuizOptions(correctWord, pa) {
        var container = document.getElementById("quizOptions");
        container.innerHTML = "";

        var field = state.direction === "en-tr" ? "turkish" : "english";
        var correctVal = correctWord[field];

        var candidates = [];
        for (var i = 0; i < state.distractorPool.length; i++) {
            var item = state.distractorPool[i];
            if (item[field] && item[field].toLowerCase() !== correctVal.toLowerCase()) {
                var alreadyIn = false;
                for (var k = 0; k < candidates.length; k++) {
                    if (candidates[k].toLowerCase() === item[field].toLowerCase()) {
                        alreadyIn = true;
                        break;
                    }
                }
                if (!alreadyIn) {
                    candidates.push(item[field]);
                }
            }
        }

        var chosenDistractors = shuffleArray(candidates).slice(0, 3);
        var options = shuffleArray([correctVal].concat(chosenDistractors));

        for (var m = 0; m < options.length; m++) {
            (function (optText) {
                var btn = document.createElement("button");
                btn.type = "button";
                btn.className = "quiz-option";
                btn.textContent = optText;
                btn.addEventListener("click", function () {
                    handleQuizChoice(btn, optText, correctVal, pa);
                });
                container.appendChild(btn);
            })(options[m]);
        }
    }

    function handleQuizChoice(btn, chosenText, correctText, pa) {
        if (state.quizLocked) return;

        if (chosenText === correctText) {
            state.quizLocked = true;
            btn.classList.add("correct");
            if (!state.quizHadWrongOnCurrent) {
                state.quizCorrectFirstTry++;
            }
            // Always pronounce the English word on correct answer for reinforcement
            if (state.autoSpeak) {
                speakText(state.currentWord.english, "en-US", 0.85);
            }
            setTimeout(function () {
                state.queue.shift();
                state.learnedCount++;
                nextWord();
            }, 800);
        } else {
            state.quizHadWrongOnCurrent = true;
            btn.classList.add("wrong");
            btn.disabled = true;
        }
    }

    function finishSession() {
        document.getElementById("progressBar").style.width = "100%";
        if (state.sessionKey && state.sessionKey !== "review") {
            markDayCompleted(state.sessionKey);
        }

        var total = state.originalWords.length;
        var summary = state.sessionTitle + " — " + total + " kelimeyi başarıyla tamamladın!";
        if (state.mode === "quiz") {
            summary += " (İlk denemede " + state.quizCorrectFirstTry + " / " + total + " doğru ⭐)";
        }
        document.getElementById("doneSummary").textContent = summary;
        showView("doneView");
        loadHomeData();
    }

    // --- Event Listeners ---
    function syncControlButtons() {
        document.getElementById("dirEnTr").classList.toggle("active", state.direction === "en-tr");
        document.getElementById("dirTrEn").classList.toggle("active", state.direction === "tr-en");
        document.getElementById("modeCards").classList.toggle("active", state.mode === "cards");
        document.getElementById("modeQuiz").classList.toggle("active", state.mode === "quiz");
        document.getElementById("autoSpeakToggle").checked = state.autoSpeak;
        if (!ttsSupported) {
            document.getElementById("ttsStatus").textContent = "🔇 Ses desteklenmiyor";
        }
    }

    function setDirection(dir) {
        state.direction = dir;
        localStorage.setItem("kelime_dir", dir);
        syncControlButtons();
        if (!document.getElementById("studyView").classList.contains("hidden")) {
            state.revealed = false;
            renderCurrentWord();
        }
    }

    function setMode(mode) {
        state.mode = mode;
        localStorage.setItem("kelime_mode", mode);
        syncControlButtons();
        if (!document.getElementById("studyView").classList.contains("hidden")) {
            state.revealed = false;
            renderCurrentWord();
        }
    }

    document.getElementById("dirEnTr").addEventListener("click", function () { setDirection("en-tr"); });
    document.getElementById("dirTrEn").addEventListener("click", function () { setDirection("tr-en"); });
    document.getElementById("modeCards").addEventListener("click", function () { setMode("cards"); });
    document.getElementById("modeQuiz").addEventListener("click", function () { setMode("quiz"); });

    document.getElementById("autoSpeakToggle").addEventListener("change", function (e) {
        state.autoSpeak = e.target.checked;
        localStorage.setItem("kelime_autospeak", state.autoSpeak ? "true" : "false");
    });

    document.getElementById("startTodayBtn").addEventListener("click", function () {
        if (state.todayDate) {
            startDaySession(state.todayDate, "Bugün");
        }
    });

    document.getElementById("startReviewBtn").addEventListener("click", startReviewSession);

    document.getElementById("backHomeBtn").addEventListener("click", function () {
        if (ttsSupported) window.speechSynthesis.cancel();
        showView("homeView");
    });

    document.getElementById("brandHome").addEventListener("click", function (e) {
        e.preventDefault();
        if (ttsSupported) window.speechSynthesis.cancel();
        showView("homeView");
    });

    document.getElementById("revealBtn").addEventListener("click", revealCard);
    document.getElementById("knewBtn").addEventListener("click", markKnew);
    document.getElementById("retryBtn").addEventListener("click", markRetry);

    document.getElementById("speakQuestionBtn").addEventListener("click", function (e) {
        e.stopPropagation();
        if (!state.currentWord) return;
        var pa = getPromptAndAnswer(state.currentWord);
        speakText(pa.promptText, pa.promptLang, 0.85);
    });

    document.getElementById("speakQuestionSlowBtn").addEventListener("click", function (e) {
        e.stopPropagation();
        if (!state.currentWord) return;
        var pa = getPromptAndAnswer(state.currentWord);
        speakText(pa.promptText, pa.promptLang, 0.55);
    });

    document.getElementById("speakAnswerBtn").addEventListener("click", function (e) {
        e.stopPropagation();
        if (!state.currentWord) return;
        var pa = getPromptAndAnswer(state.currentWord);
        speakText(pa.answerText, pa.answerLang, 0.85);
    });

    document.getElementById("speakAnswerSlowBtn").addEventListener("click", function (e) {
        e.stopPropagation();
        if (!state.currentWord) return;
        var pa = getPromptAndAnswer(state.currentWord);
        speakText(pa.answerText, pa.answerLang, 0.55);
    });

    document.getElementById("speakQuizBtn").addEventListener("click", function () {
        if (!state.currentWord) return;
        var pa = getPromptAndAnswer(state.currentWord);
        speakText(pa.promptText, pa.promptLang, 0.85);
    });

    document.getElementById("speakQuizSlowBtn").addEventListener("click", function () {
        if (!state.currentWord) return;
        var pa = getPromptAndAnswer(state.currentWord);
        speakText(pa.promptText, pa.promptLang, 0.55);
    });

    document.getElementById("restartSessionBtn").addEventListener("click", function () {
        beginSession(state.sessionKey, state.sessionTitle, state.originalWords);
    });

    document.getElementById("doneHomeBtn").addEventListener("click", function () {
        showView("homeView");
    });

    // Init
    syncControlButtons();
    loadHomeData();
})();
