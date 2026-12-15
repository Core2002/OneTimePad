(function () {
    "use strict";

    var els = {
        tabs: Array.prototype.slice.call(document.querySelectorAll(".tab")),
        tabEncrypt: document.getElementById("tab-encrypt"),
        tabDecrypt: document.getElementById("tab-decrypt"),
        panelEncrypt: document.getElementById("panel-encrypt"),
        panelDecrypt: document.getElementById("panel-decrypt"),
        encryptForm: document.getElementById("encrypt-form"),
        plainText: document.getElementById("plain-text"),
        groupNumber: document.getElementById("group-number"),
        encryptBtn: document.getElementById("encrypt-btn"),
        encryptError: document.getElementById("encrypt-error"),
        encryptResult: document.getElementById("encrypt-result"),
        encryptMeta: document.getElementById("encrypt-meta"),
        sharesList: document.getElementById("shares-list"),
        copyAllBtn: document.getElementById("copy-all-btn"),
        toDecryptBtn: document.getElementById("to-decrypt-btn"),
        decryptForm: document.getElementById("decrypt-form"),
        keyGroupJson: document.getElementById("key-group-json"),
        decryptBtn: document.getElementById("decrypt-btn"),
        decryptError: document.getElementById("decrypt-error"),
        decryptResult: document.getElementById("decrypt-result"),
        plaintextOutput: document.getElementById("plaintext-output"),
        copyPlainBtn: document.getElementById("copy-plain-btn"),
        toast: document.getElementById("toast")
    };

    var lastKeyGroupText = "";
    var toastTimer = null;

    /* ---------- 标签页切换 ---------- */
    function activateTab(name, focus) {
        var encryptActive = name === "encrypt";
        els.tabEncrypt.classList.toggle("is-active", encryptActive);
        els.tabDecrypt.classList.toggle("is-active", !encryptActive);
        els.tabEncrypt.setAttribute("aria-selected", String(encryptActive));
        els.tabDecrypt.setAttribute("aria-selected", String(!encryptActive));
        els.tabEncrypt.tabIndex = encryptActive ? 0 : -1;
        els.tabDecrypt.tabIndex = encryptActive ? -1 : 0;
        els.panelEncrypt.hidden = !encryptActive;
        els.panelDecrypt.hidden = encryptActive;
        if (focus) {
            (encryptActive ? els.tabEncrypt : els.tabDecrypt).focus();
        }
    }

    els.tabEncrypt.addEventListener("click", function () {
        activateTab("encrypt", false);
    });
    els.tabDecrypt.addEventListener("click", function () {
        activateTab("decrypt", false);
    });
    els.tabs.forEach(function (tab) {
        tab.addEventListener("keydown", function (event) {
            if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") {
                return;
            }
            var next = event.target === els.tabEncrypt ? els.tabDecrypt : els.tabEncrypt;
            activateTab(next === els.tabEncrypt ? "encrypt" : "decrypt", true);
            event.preventDefault();
        });
    });

    /* ---------- 提示信息 ---------- */
    function showError(element, message) {
        element.textContent = message;
        element.hidden = false;
    }

    function clearError(element) {
        element.textContent = "";
        element.hidden = true;
    }

    function showToast(message) {
        els.toast.textContent = message;
        els.toast.hidden = false;
        window.clearTimeout(toastTimer);
        toastTimer = window.setTimeout(function () {
            els.toast.hidden = true;
        }, 1800);
    }

    function setBusy(button, busy, idleLabel, busyLabel) {
        button.disabled = busy;
        button.textContent = busy ? busyLabel : idleLabel;
    }

    /* ---------- 剪贴板 ---------- */
    function copyText(text, successMessage) {
        if (navigator.clipboard && window.isSecureContext) {
            navigator.clipboard.writeText(text).then(function () {
                showToast(successMessage);
            }, function () {
                fallbackCopy(text, successMessage);
            });
            return;
        }
        fallbackCopy(text, successMessage);
    }

    function fallbackCopy(text, successMessage) {
        var helper = document.createElement("textarea");
        helper.value = text;
        helper.setAttribute("readonly", "");
        helper.style.position = "fixed";
        helper.style.top = "-1000px";
        helper.style.opacity = "0";
        document.body.appendChild(helper);
        helper.select();
        var ok = false;
        try {
            ok = document.execCommand("copy");
        } catch (e) {
            ok = false;
        }
        document.body.removeChild(helper);
        showToast(ok ? successMessage : "复制失败，请手动选择文本复制");
    }

    /* ---------- 接口调用 ---------- */
    function postForm(url, params) {
        return fetch(url, {
            method: "POST",
            headers: {
                "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8"
            },
            body: new URLSearchParams(params).toString()
        }).then(function (response) {
            return response.text().then(function (text) {
                if (!response.ok) {
                    var message = "请求失败（HTTP " + response.status + "）";
                    try {
                        var data = JSON.parse(text);
                        if (data && typeof data.error === "string" && data.error) {
                            message = data.error;
                        }
                    } catch (e) {
                        if (text) {
                            message = text;
                        }
                    }
                    throw new Error(message);
                }
                return { response: response, text: text };
            });
        });
    }

    /* ---------- 加密 ---------- */
    function renderShares(keyGroupText) {
        var shares;
        try {
            shares = JSON.parse(keyGroupText);
        } catch (e) {
            shares = null;
        }
        els.sharesList.textContent = "";
        if (!Array.isArray(shares)) {
            els.sharesList.textContent = keyGroupText;
            return;
        }
        shares.forEach(function (share, index) {
            var item = document.createElement("li");
            item.className = "share";

            var badge = document.createElement("span");
            badge.className = "share-index";
            badge.textContent = String(index + 1);
            badge.setAttribute("aria-label", "第 " + (index + 1) + " 份");

            var value = document.createElement("code");
            value.className = "share-value";
            value.textContent = share;

            var button = document.createElement("button");
            button.type = "button";
            button.className = "btn";
            button.textContent = "复制";
            button.addEventListener("click", function () {
                copyText(share, "已复制第 " + (index + 1) + " 份分额");
            });

            item.appendChild(badge);
            item.appendChild(value);
            item.appendChild(button);
            els.sharesList.appendChild(item);
        });
    }

    els.encryptForm.addEventListener("submit", function (event) {
        event.preventDefault();
        clearError(els.encryptError);

        var plainText = els.plainText.value;
        if (plainText.length === 0) {
            showError(els.encryptError, "请输入要加密的明文");
            els.plainText.focus();
            return;
        }
        var groupNumber = parseInt(els.groupNumber.value, 10);
        if (!isFinite(groupNumber)) {
            showError(els.encryptError, "请选择有效的密钥组份数");
            return;
        }

        setBusy(els.encryptBtn, true, "加密", "加密中…");
        postForm("/api/encryption", {
            plainText: plainText,
            groupNumber: String(groupNumber)
        }).then(function (result) {
            var data = JSON.parse(result.text);
            lastKeyGroupText = data.keyGroupText || "";
            var shares = [];
            try {
                shares = JSON.parse(lastKeyGroupText);
            } catch (e) {
                shares = [];
            }
            var shareLength = shares.length > 0 ? Math.floor(String(shares[0]).length / 2) : 0;
            els.encryptMeta.textContent = "共 " + shares.length + " 份分额，每份 " +
                shareLength + " 字节（" + String(shares.length > 0 ? shares[0] : "").length + " 个十六进制字符）";
            renderShares(lastKeyGroupText);
            els.encryptResult.hidden = false;
        }).catch(function (error) {
            els.encryptResult.hidden = true;
            showError(els.encryptError, error.message || "加密失败，请检查服务是否可用");
        }).finally(function () {
            setBusy(els.encryptBtn, false, "加密", "加密中…");
        });
    });

    els.copyAllBtn.addEventListener("click", function () {
        if (lastKeyGroupText) {
            copyText(lastKeyGroupText, "已复制完整密钥组");
        }
    });

    els.toDecryptBtn.addEventListener("click", function () {
        els.keyGroupJson.value = lastKeyGroupText;
        activateTab("decrypt", false);
        clearError(els.decryptError);
        els.keyGroupJson.focus();
    });

    /* ---------- 解密 ---------- */
    els.decryptForm.addEventListener("submit", function (event) {
        event.preventDefault();
        clearError(els.decryptError);

        var keyGroupJson = els.keyGroupJson.value.trim();
        if (keyGroupJson.length === 0) {
            showError(els.decryptError, "请粘贴密钥组 JSON 数组");
            els.keyGroupJson.focus();
            return;
        }

        setBusy(els.decryptBtn, true, "解密", "解密中…");
        postForm("/api/decryption", {
            hexKeyGroupJson: keyGroupJson
        }).then(function (result) {
            els.plaintextOutput.textContent = result.text;
            els.decryptResult.hidden = false;
        }).catch(function (error) {
            els.decryptResult.hidden = true;
            showError(els.decryptError, error.message || "解密失败，请检查密钥组是否完整");
        }).finally(function () {
            setBusy(els.decryptBtn, false, "解密", "解密中…");
        });
    });

    els.copyPlainBtn.addEventListener("click", function () {
        copyText(els.plaintextOutput.textContent, "已复制明文");
    });
})();
