(() => {
  "use strict";

  const LYRICS_NAMESPACE = "urn:x-cast:com.convx.music.lyrics";

  const body = document.body;
  const backdropEl = document.getElementById("backdrop");
  const artworkEl = document.getElementById("artwork");
  const titleEl = document.getElementById("track-title");
  const artistEl = document.getElementById("track-artist");
  const albumEl = document.getElementById("track-album");
  const progressFillEl = document.getElementById("progress-fill");
  const timeCurrentEl = document.getElementById("time-current");
  const timeDurationEl = document.getElementById("time-duration");
  const loadingStatusEl = document.getElementById("loading-status");
  const lyricsScrollEl = document.getElementById("lyrics-scroll");
  const lyricsListEl = document.getElementById("lyrics-list");

  const state = {
    currentMediaId: null,
    lyricsMediaId: null,
    pendingLyricsPayload: null,
    synced: false,
    lines: [],
    lineNodes: [],
    activeLineIndex: -1,
    durationSec: 0,
    isPlaying: false,
  };

  function formatTime(sec) {
    if (!Number.isFinite(sec) || sec < 0) return "0:00";
    const total = Math.floor(sec);
    const mins = Math.floor(total / 60);
    const secs = total % 60;
    return mins + ":" + String(secs).padStart(2, "0");
  }

  function setLoading(isLoading, label) {
    body.classList.toggle("state-loading", isLoading);
    if (label && loadingStatusEl) {
      loadingStatusEl.textContent = label;
    }
  }

  function clearLyrics() {
    state.lyricsMediaId = null;
    state.synced = false;
    state.lines = [];
    state.lineNodes = [];
    state.activeLineIndex = -1;
    body.classList.remove("has-synced-lyrics");
    if (lyricsListEl) {
      lyricsListEl.textContent = "";
      lyricsListEl.style.transform = "translate3d(0, 0, 0)";
    }
  }

  function renderLyricsPayload(payload) {
    if (!payload || typeof payload !== "object") {
      clearLyrics();
      return;
    }

    // If custom lyrics arrive before MEDIA_INFORMATION_CHANGED (common on cold start or
    // fast track switch with cached lyrics), stash them until the matching track loads.
    if (
      payload.mediaId &&
      (!state.currentMediaId || payload.mediaId !== state.currentMediaId)
    ) {
      state.pendingLyricsPayload = payload;
      return;
    }

    // Synced-only rule: plain/empty payloads strictly hide the left lyrics column.
    if (!payload.synced || !Array.isArray(payload.lines) || payload.lines.length === 0) {
      clearLyrics();
      state.lyricsMediaId = payload.mediaId || state.currentMediaId;
      return;
    }

    state.lyricsMediaId = payload.mediaId || state.currentMediaId;
    state.synced = true;
    state.lines = payload.lines;
    state.activeLineIndex = -1;
    state.lineNodes = [];

    const fragment = document.createDocumentFragment();
    for (let i = 0; i < payload.lines.length; i++) {
      const line = payload.lines[i];
      const div = document.createElement("div");
      div.className = "lyric-line";

      const wordNodes = [];
      if (Array.isArray(line.words) && line.words.length > 0) {
        for (let w = 0; w < line.words.length; w++) {
          const word = line.words[w];
          const span = document.createElement("span");
          span.className = "lyric-word";
          span.textContent = (w > 0 ? " " : "") + (word.w || "");
          div.appendChild(span);
          wordNodes.push({
            el: span,
            startMs: Number(word.t) || 0,
            endMs: Number(word.e) || 0,
          });
        }
      } else {
        div.textContent = line.text || "";
      }

      fragment.appendChild(div);
      state.lineNodes.push({
        el: div,
        timeMs: Number(line.t) || 0,
        wordNodes,
      });
    }

    lyricsListEl.textContent = "";
    lyricsListEl.appendChild(fragment);
    lyricsListEl.style.transform = "translate3d(0, 0, 0)";
    body.classList.add("has-synced-lyrics");
  }

  function findActiveLineIndex(timeMs) {
    const lines = state.lineNodes;
    if (lines.length === 0) return -1;
    let low = 0;
    let high = lines.length - 1;
    let ans = -1;
    while (low <= high) {
      const mid = (low + high) >> 1;
      if (lines[mid].timeMs <= timeMs) {
        ans = mid;
        low = mid + 1;
      } else {
        high = mid - 1;
      }
    }
    return ans;
  }

  function scrollToLine(index) {
    if (!lyricsScrollEl || !lyricsListEl || index < 0 || index >= state.lineNodes.length) {
      return;
    }
    const targetEl = state.lineNodes[index].el;
    const viewportH = lyricsScrollEl.clientHeight;
    const desiredTop = targetEl.offsetTop - viewportH * 0.36 + targetEl.offsetHeight * 0.5;
    const clampedY = Math.max(0, desiredTop);
    lyricsListEl.style.transform = "translate3d(0, " + (-clampedY).toFixed(1) + "px, 0)";
  }

  function updateLyricsHighlight(timeMs) {
    if (!state.synced || state.lineNodes.length === 0) return;

    const nextIndex = findActiveLineIndex(timeMs);
    if (nextIndex !== state.activeLineIndex) {
      state.activeLineIndex = nextIndex;
      for (let i = 0; i < state.lineNodes.length; i++) {
        const el = state.lineNodes[i].el;
        el.classList.toggle("is-active", i === nextIndex);
        el.classList.toggle("is-past", nextIndex >= 0 && i < nextIndex);
      }
      if (nextIndex >= 0) {
        scrollToLine(nextIndex);
      }
    }

    if (nextIndex >= 0) {
      const activeWords = state.lineNodes[nextIndex].wordNodes;
      if (activeWords.length > 0) {
        for (let w = 0; w < activeWords.length; w++) {
          activeWords[w].el.classList.toggle("is-sung", timeMs >= activeWords[w].startMs);
        }
      }
    }
  }

  function updateMetadataFromMediaInfo(mediaInfo) {
    if (!mediaInfo) return;
    const mediaId =
      (mediaInfo.customData && mediaInfo.customData.mediaId) ||
      mediaInfo.contentId ||
      null;

    if (mediaId !== state.currentMediaId) {
      state.currentMediaId = mediaId;
      if (state.pendingLyricsPayload && state.pendingLyricsPayload.mediaId === mediaId) {
        const pending = state.pendingLyricsPayload;
        state.pendingLyricsPayload = null;
        renderLyricsPayload(pending);
      } else if (state.lyricsMediaId !== mediaId) {
        // Clear stale lyrics immediately when switching tracks until synced payload arrives.
        clearLyrics();
      }
    }

    const meta = mediaInfo.metadata || {};
    titleEl.textContent = meta.title || "Loopin";
    artistEl.textContent = meta.artist || meta.subtitle || "";
    albumEl.textContent = meta.albumName || "";

    const imageUrl =
      Array.isArray(meta.images) && meta.images.length > 0 && meta.images[0].url
        ? meta.images[0].url
        : "";

    if (imageUrl) {
      artworkEl.src = imageUrl;
      backdropEl.style.backgroundImage = 'url("' + imageUrl.replace(/"/g, '\\"') + '")';
    } else {
      artworkEl.removeAttribute("src");
      backdropEl.style.backgroundImage = "none";
    }

    if (Number.isFinite(mediaInfo.duration) && mediaInfo.duration > 0) {
      state.durationSec = mediaInfo.duration;
      timeDurationEl.textContent = formatTime(mediaInfo.duration);
    }
  }

  function startCastReceiver() {
    if (!window.cast || !window.cast.framework) {
      setLoading(false, "Loopin");
      return;
    }

    const context = cast.framework.CastReceiverContext.getInstance();
    const playerManager = context.getPlayerManager();

    context.addCustomMessageListener(LYRICS_NAMESPACE, (event) => {
      try {
        const data = typeof event.data === "string" ? JSON.parse(event.data) : event.data;
        renderLyricsPayload(data);
      } catch (_err) {
        clearLyrics();
      }
    });

    playerManager.addEventListener(cast.framework.events.EventType.MEDIA_INFORMATION_CHANGED, () => {
      updateMetadataFromMediaInfo(playerManager.getMediaInformation());
    });

    playerManager.addEventListener(cast.framework.events.EventType.BUFFERING, (event) => {
      if (event.isBuffering && !state.currentMediaId) {
        setLoading(true, "Loopin");
      }
    });

    playerManager.addEventListener(cast.framework.events.EventType.PLAYING, () => {
      state.isPlaying = true;
      body.classList.remove("state-paused");
      setLoading(false);
      updateMetadataFromMediaInfo(playerManager.getMediaInformation());
    });

    playerManager.addEventListener(cast.framework.events.EventType.PAUSE, () => {
      state.isPlaying = false;
      body.classList.add("state-paused");
      setLoading(false);
    });

    playerManager.addEventListener(cast.framework.events.EventType.MEDIA_FINISHED, () => {
      state.isPlaying = false;
    });

    function tick() {
      const currentSec = playerManager.getCurrentTimeSec();
      const durationSec = playerManager.getDurationSec() || state.durationSec;
      if (Number.isFinite(currentSec) && currentSec >= 0) {
        timeCurrentEl.textContent = formatTime(currentSec);
        if (Number.isFinite(durationSec) && durationSec > 0) {
          timeDurationEl.textContent = formatTime(durationSec);
          const pct = Math.max(0, Math.min(100, (currentSec / durationSec) * 100));
          progressFillEl.style.width = pct.toFixed(2) + "%";
        }
        updateLyricsHighlight(currentSec * 1000);
      }
      window.requestAnimationFrame(tick);
    }
    window.requestAnimationFrame(tick);

    const options = new cast.framework.CastReceiverOptions();
    options.disableIdleTimeout = false;
    options.maxInactivity = 300;
    context.start(options);
  }

  startCastReceiver();
})();
