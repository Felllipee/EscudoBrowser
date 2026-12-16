package com.example.adblock

object AdBlockScripts {

    fun buildProtectionScript(
        cosmeticFilterEnabled: Boolean,
        popupBlockEnabled: Boolean,
        blockCookiesAndAntiAdblock: Boolean,
        customZappedSelectors: Set<String>
    ): String {
        val zappedRules = customZappedSelectors
            .map { it.replace("\"", "").replace("'", "").trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")

        val cookieSelectors = if (blockCookiesAndAntiAdblock) {
            """
            #onetrust-banner-sdk,
            #onetrust-consent-sdk,
            .onetrust-pc-dark-filter,
            #CybotCookiebotDialog,
            #CybotCookiebotDialogBodyUnderlay,
            .qc-cmp2-container,
            #didomi-host,
            .fc-consent-root,
            .fc-dialog-overlay,
            .cc-window,
            .cc-banner,
            #cookie-law-info-bar,
            .cookie-consent-banner,
            .cookie-banner,
            [id*="cookie-banner"],
            [class*="cookie-banner"],
            [id*="cookieConsent"],
            [class*="cookieConsent"],
            [class*="lgpd"],
            [id*="lgpd"],
            [class*="adblock-modal"],
            [id*="adblock-modal"],
            .adblock-overlay,
            tp-modal,
            .tp-backdrop,
            """
        } else {
            ""
        }

        val cosmeticCss = """
            $cookieSelectors
            ${if (zappedRules.isNotEmpty()) "$zappedRules," else ""}
            ins.adsbygoogle,
            .adsbygoogle,
            [id^="google_ads_iframe"],
            [id^="div-gpt-ad"],
            [id*="taboola"],
            [class*="taboola"],
            .OUTBRAIN,
            [id*="outbrain"],
            [class*="outbrain"],
            [class*="mgid"],
            [id*="mgid"],
            .ad-banner,
            .ad-container,
            .ad-slot,
            .ad-wrapper,
            .ad-box,
            .ad-unit,
            .ad-leaderboard,
            .ad-sticky,
            .sticky-ad,
            .floating-ad,
            .advertisement,
            .sponsored-post,
            .sponsored-content,
            [data-ad-slot],
            [data-ad-client],
            [data-google-query-id],
            [aria-label="Advertisement"],
            [aria-label="Sponsored"],
            [aria-label="Anúncio"],
            [aria-label="Publicidade"],
            iframe[src*="doubleclick"],
            iframe[src*="googlesyndication"],
            iframe[src*="adnxs"],
            iframe[src*="taboola"],
            iframe[src*="outbrain"],
            iframe[src*="criteo"],
            iframe[src*="exoclick"],
            iframe[src*="adsterra"],
            iframe[id*="google_ads"],
            ytd-ad-slot-renderer,
            ytd-in-feed-ad-layout-renderer,
            ytd-banner-promo-renderer,
            ytd-statement-banner-renderer,
            ytd-promoted-sparkles-web-renderer,
            ytm-promoted-sparkles-web-renderer,
            ytm-promoted-video-renderer,
            ytm-companion-ad-renderer,
            ytd-companion-slot-renderer,
            ytmusic-mealbar-promo-renderer,
            ytmusic-statement-banner-renderer,
            #masthead-ad,
            #player-ads,
            .ytp-ad-overlay-container,
            .ytp-ad-text-overlay,
            .ytp-ad-image-overlay,
            .ytp-ad-action-interstitial,
            .video-ads,
            .ytp-ad-module {
                display: none !important;
                visibility: hidden !important;
                opacity: 0 !important;
                width: 0 !important;
                height: 0 !important;
                min-height: 0 !important;
                max-height: 0 !important;
                pointer-events: none !important;
            }
        """.trimIndent().replace("\n", " ")

        return """
            (function() {
                try {
                    ${if (popupBlockEnabled) """
                    if (!window.__escudoPopupHooked) {
                        window.__escudoPopupHooked = true;
                        window.open = function() { return null; };
                    }
                    """ else ""}

                    // YouTube & YouTube Music Ad-Payload Stripper (strips adPlacements/playerAds)
                    if (!window.__escudoYtHooked &&
                        (location.hostname.indexOf('youtube.com') !== -1 || location.hostname.indexOf('youtu.be') !== -1)) {
                        window.__escudoYtHooked = true;
                        function stripYtAds(obj) {
                            if (!obj || typeof obj !== 'object') return obj;
                            try {
                                delete obj.adPlacements;
                                delete obj.playerAds;
                                delete obj.adSlots;
                                delete obj.adBreakHeartbeatParams;
                                if (obj.playerResponse) stripYtAds(obj.playerResponse);
                            } catch (e) {}
                            return obj;
                        }
                        if (window.ytInitialPlayerResponse) {
                            stripYtAds(window.ytInitialPlayerResponse);
                        }
                        var origFetch = window.fetch;
                        if (origFetch) {
                            window.fetch = function() {
                                var url = arguments[0] && arguments[0].url ? arguments[0].url : String(arguments[0] || '');
                                return origFetch.apply(this, arguments).then(function(resp) {
                                    if (url.indexOf('/youtubei/v1/player') !== -1 ||
                                        url.indexOf('/youtubei/v1/next') !== -1 ||
                                        url.indexOf('/youtubei/v1/browse') !== -1) {
                                        try {
                                            var clone = resp.clone();
                                            return clone.json().then(function(data) {
                                                stripYtAds(data);
                                                var body = JSON.stringify(data);
                                                return new Response(body, {
                                                    status: resp.status,
                                                    statusText: resp.statusText,
                                                    headers: resp.headers
                                                });
                                            }).catch(function() { return resp; });
                                        } catch (e) {
                                            return resp;
                                        }
                                    }
                                    return resp;
                                });
                            };
                        }
                        var origParse = JSON.parse;
                        JSON.parse = function(text, reviver) {
                            var res = origParse.call(this, text, reviver);
                            if (res && typeof res === 'object' && (res.adPlacements || res.playerAds || res.adSlots)) {
                                stripYtAds(res);
                            }
                            return res;
                        };
                    }

                    ${if (cosmeticFilterEnabled) """
                    var styleId = 'escudoweb-cosmetic-style';
                    var css = "$cosmeticCss";
                    var existingStyle = document.getElementById(styleId);
                    if (!existingStyle) {
                        var style = document.createElement('style');
                        style.id = styleId;
                        style.type = 'text/css';
                        style.appendChild(document.createTextNode(css));
                        (document.head || document.documentElement).appendChild(style);
                    } else if (existingStyle.textContent !== css) {
                        existingStyle.textContent = css;
                    }

                    function cleanPage() {
                        try {
                            var skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern, .ytp-ad-overlay-close-button');
                            if (skipBtn) { skipBtn.click(); }
                            var adShowing = document.querySelector('.ad-showing, .ad-interrupting');
                            if (adShowing) {
                                var adVideo = adShowing.querySelector('video') || document.querySelector('video');
                                if (adVideo && adVideo.duration && isFinite(adVideo.duration)) {
                                    adVideo.muted = true;
                                    adVideo.playbackRate = 16;
                                    adVideo.currentTime = Math.max(0, adVideo.duration - 0.1);
                                }
                            }
                            ${if (blockCookiesAndAntiAdblock) """
                            if (document.documentElement && getComputedStyle(document.documentElement).overflow === 'hidden') {
                                document.documentElement.style.setProperty('overflow', 'auto', 'important');
                            }
                            if (document.body && getComputedStyle(document.body).overflow === 'hidden') {
                                document.body.style.setProperty('overflow', 'auto', 'important');
                            }
                            var dismissBtns = document.querySelectorAll('ytmusic-mealbar-promo-renderer #dismiss-button, ytd-popup-container yt-button-renderer#dismiss-button');
                            for (var d = 0; d < dismissBtns.length; d++) {
                                dismissBtns[d].click();
                            }
                            """ else ""}
                        } catch (err) {}
                    }

                    cleanPage();

                    if (!window.__escudoObserverActive && document.documentElement) {
                        window.__escudoObserverActive = true;
                        var timer = null;
                        var observer = new MutationObserver(function() {
                            if (timer) return;
                            timer = setTimeout(function() {
                                timer = null;
                                cleanPage();
                            }, 200);
                        });
                        observer.observe(document.documentElement, { childList: true, subtree: true });
                    }
                    """ else ""}
                } catch (e) {}
            })();
        """.trimIndent()
    }

    fun buildZapperScript(enable: Boolean): String {
        if (!enable) {
            return """
                (function() {
                    try {
                        window.__escudoZapperActive = false;
                        if (window.__escudoZapperOverlay) {
                            window.__escudoZapperOverlay.remove();
                            window.__escudoZapperOverlay = null;
                        }
                    } catch (e) {}
                })();
            """.trimIndent()
        }

        return """
            (function() {
                try {
                    window.__escudoZapperActive = true;
                    function buildCssSelector(el) {
                        if (!el || el.nodeType !== 1) return '';
                        if (el.id && /^[A-Za-z_][A-Za-z0-9_-]*$/.test(el.id)) {
                            return '#' + el.id;
                        }
                        var parts = [];
                        var curr = el;
                        while (curr && curr.nodeType === 1 && curr !== document.body && curr !== document.documentElement && parts.length < 4) {
                            var tag = curr.tagName.toLowerCase();
                            if (curr.id && /^[A-Za-z_][A-Za-z0-9_-]*$/.test(curr.id)) {
                                parts.unshift('#' + curr.id);
                                break;
                            }
                            var cls = '';
                            if (curr.className && typeof curr.className === 'string') {
                                var validClasses = curr.className.trim().split(/\s+/).filter(function(c) {
                                    return /^[A-Za-z_][A-Za-z0-9_-]*$/.test(c) && c.length < 40;
                                }).slice(0, 2);
                                if (validClasses.length > 0) cls = '.' + validClasses.join('.');
                            }
                            if (cls) {
                                parts.unshift(tag + cls);
                            } else {
                                var sib = curr, nth = 1;
                                while ((sib = sib.previousElementSibling) != null) {
                                    if (sib.tagName === curr.tagName) nth++;
                                }
                                parts.unshift(tag + ':nth-of-type(' + nth + ')');
                            }
                            curr = curr.parentElement;
                        }
                        return parts.join(' > ');
                    }

                    if (!window.__escudoZapperBound) {
                        window.__escudoZapperBound = true;
                        document.addEventListener('click', function(e) {
                            if (!window.__escudoZapperActive) return;
                            var target = e.target;
                            if (!target || target === document.body || target === document.documentElement) return;
                            e.preventDefault();
                            e.stopPropagation();
                            e.stopImmediatePropagation();
                            var selector = buildCssSelector(target);
                            target.style.setProperty('display', 'none', 'important');
                            if (window.EscudoBridge && window.EscudoBridge.onElementZapped) {
                                window.EscudoBridge.onElementZapped(selector);
                            }
                            window.__escudoZapperActive = false;
                        }, true);
                    }
                } catch (err) {}
            })();
        """.trimIndent()
    }
}
