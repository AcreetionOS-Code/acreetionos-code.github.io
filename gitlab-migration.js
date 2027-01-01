// GitLab -> GitHub migration page: remote-URL converter + copy buttons.
// Client-side only, no external calls.
(function () {
  var NAMESPACE_MAP = {
    'natalie': 'spivanatalie64',
    'cobra3282000': 'AcreetionOS-Code',
    'acreetionos-code': 'AcreetionOS-Code'
  };

  // Convert an old gitlab.acreetionos.org remote URL to its GitHub counterpart.
  // Returns { ok: true, url: string, transport: 'ssh'|'https' } or
  //         { ok: false, error: string }.
  function convertGitlabUrl(input) {
    var raw = (input || '').trim();
    if (!raw) {
      return { ok: false, error: 'Paste your old GitLab remote URL first.' };
    }
    var transport = null;
    var rest = null;
    var m = raw.match(/^git@gitlab\.acreetionos\.org:(.+)$/);
    if (m) {
      transport = 'ssh';
      rest = m[1];
    } else {
      m = raw.match(/^ssh:\/\/(?:git@)?gitlab\.acreetionos\.org\/(.+)$/);
      if (m) {
        transport = 'ssh';
        rest = m[1];
      } else {
        m = raw.match(/^https?:\/\/gitlab\.acreetionos\.org\/(.+)$/);
        if (m) {
          transport = 'https';
          rest = m[1];
        }
      }
    }
    if (!transport) {
      return { ok: false, error: 'That does not look like a gitlab.acreetionos.org remote URL. Expected something like git@gitlab.acreetionos.org:cobra3282000/acreetionos.git or https://gitlab.acreetionos.org/natalie/ace.git' };
    }
    rest = rest.replace(/\/+$/, '');
    var slash = rest.indexOf('/');
    if (slash < 0) {
      return { ok: false, error: 'That URL has no repository name in it. Expected <namespace>/<repo> after the GitLab host.' };
    }
    var ns = rest.substring(0, slash);
    var repoPath = rest.substring(slash + 1);
    var owner = NAMESPACE_MAP[ns];
    if (!owner) {
      return { ok: false, error: '"' + ns + '" is not one of our GitLab namespaces (natalie, cobra3282000, acreetionos-code), so there is no GitHub counterpart to generate.' };
    }
    var url = transport === 'ssh'
      ? 'git@github.com:' + owner + '/' + repoPath
      : 'https://github.com/' + owner + '/' + repoPath;
    return { ok: true, url: url, transport: transport };
  }

  function updateGenerator() {
    var input = document.getElementById('old-remote');
    var outBox = document.getElementById('generator-output');
    var errBox = document.getElementById('generator-error');
    var urlEl = document.getElementById('new-url');
    var cmdEl = document.getElementById('set-url-command');
    if (!input || !outBox || !errBox || !urlEl || !cmdEl) return;
    var res = convertGitlabUrl(input.value);
    if (!res.ok) {
      outBox.style.display = 'none';
      errBox.style.display = 'block';
      errBox.textContent = res.error;
      return;
    }
    errBox.style.display = 'none';
    outBox.style.display = 'block';
    urlEl.textContent = res.url;
    cmdEl.textContent = 'git remote set-url origin ' + res.url + '\ngit remote -v';
  }

  function copyText(text, btn) {
    function done() {
      if (!btn) return;
      var old = btn.textContent;
      btn.textContent = 'Copied!';
      setTimeout(function () { btn.textContent = old; }, 1600);
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(done, done);
    } else {
      var ta = document.createElement('textarea');
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      try { document.execCommand('copy'); } catch (e) { /* clipboard unavailable */ }
      document.body.removeChild(ta);
      done();
    }
  }

  function wireCopyButtons() {
    var buttons = document.querySelectorAll('[data-copy-target]');
    for (var i = 0; i < buttons.length; i++) {
      (function (btn) {
        btn.addEventListener('click', function () {
          var target = document.getElementById(btn.getAttribute('data-copy-target'));
          if (target) copyText(target.textContent.replace(/\s+$/, ''), btn);
        });
      })(buttons[i]);
    }
    var cmdBtn = document.getElementById('copy-command-btn');
    if (cmdBtn) {
      cmdBtn.addEventListener('click', function () {
        var cmdEl = document.getElementById('set-url-command');
        if (cmdEl) copyText(cmdEl.textContent.replace(/\s+$/, ''), cmdBtn);
      });
    }
  }

  document.addEventListener('DOMContentLoaded', function () {
    var input = document.getElementById('old-remote');
    if (input) {
      input.addEventListener('input', updateGenerator);
      input.addEventListener('change', updateGenerator);
    }
    wireCopyButtons();
    updateGenerator();
  });

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = { convertGitlabUrl: convertGitlabUrl };
  }
})();
