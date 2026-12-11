// boxlore campaign page shell. The app registers this as a document-start script for
// https://boxlore.in only, again before every load, right after a line that sets
// window.__boxloreCampaignEnvironment to the current environment (display data only).
// It applies the app's theme, font roundness, language and insets before first paint and
// exposes window.boxloreApp, a promise-based client for the BoxloreCampaign bridge.
(function () {
  'use strict';
  if (window.boxloreApp) return;
  var bridge = window.BoxloreCampaign;
  var root = document.documentElement;
  var environment = window.__boxloreCampaignEnvironment || null;
  var pending = {};
  var counter = 0;
  var TIMEOUT_MS = 5000;

  function px(value) {
    return (typeof value === 'number' && Number.isFinite(value) ? value : 0) + 'px';
  }

  function apply(env) {
    if (!env || typeof env !== 'object') return;
    var theme = env.theme || {};
    root.dataset.theme = theme.dark ? 'dark' : 'light';
    if (theme.look === 'pure') root.dataset.look = 'pure';
    else delete root.dataset.look;
    var colors = theme.colors || {};
    Object.keys(colors).forEach(function (role) {
      if (/^[a-z-]+$/.test(role) && /^#[0-9a-fA-F]{6}$/.test(colors[role])) root.style.setProperty('--' + role, colors[role]);
    });
    var font = env.font || {};
    if (typeof font.roundness === 'number') root.style.setProperty('--font-rond', String(font.roundness));
    var locale = env.locale || {};
    if (typeof locale.tag === 'string') root.setAttribute('lang', locale.tag);
    root.setAttribute('dir', locale.dir === 'rtl' ? 'rtl' : 'ltr');
    var insets = env.insets || {};
    ['top', 'right', 'bottom', 'left'].forEach(function (side) {
      root.style.setProperty('--app-inset-' + side, px(insets[side]));
    });
    var fold = env.fold?.rect;
    root.style.setProperty('--app-fold-x', px(fold ? fold.x : 0));
    root.style.setProperty('--app-fold-y', px(fold ? fold.y : 0));
    root.style.setProperty('--app-fold-width', px(fold ? fold.width : 0));
    root.style.setProperty('--app-fold-height', px(fold ? fold.height : 0));
    root.dataset.posture = typeof env.posture === 'string' ? env.posture : 'flat';
    root.dataset.motion = env.motion?.reduced ? 'reduced' : 'full';
  }

  function call(type, args) {
    return new Promise(function (resolve, reject) {
      if (!bridge) {
        reject(new Error('unsupported'));
        return;
      }
      counter += 1;
      var id = 'c' + counter;
      var timer = setTimeout(function () {
        delete pending[id];
        reject(new Error('timeout'));
      }, TIMEOUT_MS);
      pending[id] = { resolve: resolve, reject: reject, timer: timer };
      bridge.postMessage(JSON.stringify({ v: 1, id: id, type: type, args: args || {} }));
    });
  }

  function receive(event) {
    var message;
    try {
      message = JSON.parse(event.data);
    } catch (e) {
      return;
    }
    if (message?.v !== 1) return;
    if (message.event === 'environment') {
      environment = message.data;
      apply(environment);
      window.dispatchEvent(new CustomEvent('boxloreapp:environment', { detail: environment }));
      return;
    }
    var entry = pending[message.id];
    if (!entry) return;
    delete pending[message.id];
    clearTimeout(entry.timer);
    if (message.ok) entry.resolve(message.result || {});
    else entry.reject(new Error(message.error || 'failed'));
  }

  if (bridge) bridge.onmessage = receive;
  apply(environment);

  window.boxloreApp = Object.freeze({
    get environment() {
      return environment;
    },
    // The answer carries the environment as it is now; apply it, as a change may have come before hello.
    hello: function (details) {
      return call('hello', details).then(function (result) {
        if (result && typeof result === 'object' && Object.keys(result).length) {
          environment = result;
          apply(environment);
          window.dispatchEvent(new CustomEvent('boxloreapp:environment', { detail: environment }));
        }
        return result;
      });
    },
    // Waits for the fonts and two frames, so the app reveals a page that has painted.
    ready: function () {
      var fonts = document.fonts ? document.fonts.ready : Promise.resolve();
      return fonts.then(function () {
        return new Promise(function (resolve) {
          requestAnimationFrame(function () {
            requestAnimationFrame(resolve);
          });
        });
      }).then(function () {
        return call('ready');
      });
    },
    close: function () {
      return call('close');
    },
    openScreen: function (target) {
      return call('openScreen', target);
    },
    playEpisode: function (target) {
      return call('playEpisode', target);
    },
    share: function (target) {
      return call('share', target);
    },
    getEnvironment: function () {
      return call('getEnvironment');
    },
  });
})();
