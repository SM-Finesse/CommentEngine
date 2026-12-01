/* 체스 칩 화면. GET /chess/api/comment/{username} 을 불러 요약 · 하이라이트 카드를 보여 준다.
   - 응답 글자는 모두 textContent 로 넣는다 (HTML로 해석하지 않음)
   - 마지막 요청만 반영한다 (앞 요청은 취소하고, 늦게 와도 버림)
   - 닉네임은 어디에도 저장하지 않는다
   - ?mock=1 이면 mock-comment.json, ?mock=404 · ?mock=LLM_UNAVAILABLE 처럼 주면 가짜 에러 (&delay=밀리초) */
(function () {
  'use strict';

  var API = '/chess/api/comment/';
  var params = new URLSearchParams(location.search);
  var MOCK = params.has('mock') ? (params.get('mock') || '1') : null;
  var delayParam = params.has('delay') ? Number(params.get('delay')) : NaN;
  var MOCK_DELAY = delayParam >= 0 ? delayParam : 800; // 불러오는 중 화면이 보이게 기본 0.8초 (delay=0 이면 바로)

  var SPEEDS = { bullet: '불릿', blitz: '블리츠', rapid: '래피드', classical: '클래식' };

  /** error_code → 화면 문구. retry 는 Retry-After 초 (없으면 null) */
  var MESSAGES = {
    INVALID_USERNAME: function () { return '닉네임 형식이 아닙니다 (영문·숫자·_·-, 2~30자)'; },
    USER_NOT_FOUND: function () { return 'Lichess에 없는 닉네임입니다'; },
    NO_METRICS: function () { return '대국 기록이 없어 분석할 수 없습니다'; },
    SOURCE_UNAVAILABLE: function () { return 'Lichess에서 전적을 받지 못했습니다. 잠시 후 다시 시도해 주세요'; },
    SOURCE_RATE_LIMITED: function (retry) { return 'Lichess 요청이 많습니다. ' + later(retry); },
    LLM_UNAVAILABLE: function (retry) { return 'AI 코멘트를 지금 만들 수 없습니다. ' + later(retry); },
    LLM_TIMEOUT: function () { return 'AI 코멘트 생성 시간이 초과되었습니다'; },
    LLM_FORMAT: function () { return 'AI 코멘트를 만들지 못했습니다'; }
  };
  var GENERIC = '일시적인 오류가 발생했습니다';

  /** 가짜 에러: 상태 또는 error_code 로 고름 */
  var MOCK_ERRORS = [
    { status: 400, code: 'INVALID_USERNAME' },
    { status: 404, code: 'USER_NOT_FOUND' },
    { status: 422, code: 'NO_METRICS' },
    { status: 502, code: 'SOURCE_UNAVAILABLE' },
    { status: 503, code: 'SOURCE_RATE_LIMITED', retry: '60' },
    { status: 503, code: 'LLM_UNAVAILABLE', retry: '30' },
    { status: 504, code: 'LLM_TIMEOUT' },
    { status: 502, code: 'LLM_FORMAT' },
    { status: 500, code: null }
  ];

  var form = document.getElementById('search');
  var input = document.getElementById('username');
  var button = document.getElementById('submit');
  var hint = document.getElementById('input-hint');
  var loading = document.getElementById('loading');
  var errorBox = document.getElementById('error');
  var errorText = document.getElementById('error-text');
  var result = document.getElementById('result');
  var summaryText = document.getElementById('summary-text');
  var speedBox = document.getElementById('speed');
  var speedName = document.getElementById('speed-name');
  var highlights = document.getElementById('highlights');

  var seq = 0;           // 마지막 요청 번호
  var controller = null; // 진행 중인 요청 (새 요청이 오면 취소)

  // ── 로고: 서비스 선택 화면 (조각 11 engine-logo.js 와 같은 규칙: {host} = 지금 접속한 주소)
  var host = location.hostname.indexOf(':') >= 0 ? '[' + location.hostname + ']' : location.hostname;
  document.getElementById('engine-home').href = 'http://{host}:8090/'.replace(/\{host\}/g, host);

  function later(retry) {
    return retry ? retry + '초 뒤 다시 시도해 주세요' : '잠시 후 다시 시도해 주세요';
  }

  /** Retry-After 는 초 단위 숫자만 읽는다 (날짜 형식 · 깨진 값은 무시) */
  function retrySeconds(value) {
    var n = Number(String(value || '').trim());
    return Number.isInteger(n) && n > 0 ? n : null;
  }

  function show(state) {
    loading.hidden = state !== 'loading';
    errorBox.hidden = state !== 'error';
    result.hidden = state !== 'result';
    button.disabled = state === 'loading';
  }

  function clearResult() {
    summaryText.textContent = '';
    speedName.textContent = '—';
    speedBox.hidden = true;
    highlights.replaceChildren();
  }

  function showError(code, retry) {
    clearResult();
    var message = MESSAGES[code];
    errorText.textContent = message ? message(retry) : GENERIC;
    show('error');
  }

  function el(tag, className, text) {
    var e = document.createElement(tag);
    e.className = className;
    if (text != null) e.textContent = String(text);
    return e;
  }

  function render(data) {
    clearResult();
    summaryText.textContent = data.summary || '';
    var speed = SPEEDS[data.speed];
    if (speed) {
      speedName.textContent = speed;
      speedBox.hidden = false;
    }
    // 받은 순서 그대로, 기록지 한 줄에 하나
    data.highlights.forEach(function (h) {
      var li = el('li', 'row');
      li.appendChild(el('p', 'row-label', h.label));
      li.appendChild(el('p', 'row-value', h.value_text));
      li.appendChild(el('p', 'row-sentence', h.sentence));
      highlights.appendChild(li);
    });
    show('result');
  }

  function isComment(data) {
    return data && typeof data === 'object' && Array.isArray(data.highlights);
  }

  /** 응답 하나를 읽어 { ok, data } 또는 { ok:false, code, retry } 로 */
  function read(res) {
    return res.text().then(function (body) {
      var data = null;
      try { data = body ? JSON.parse(body) : null; } catch (e) { data = null; }
      if (res.ok && isComment(data)) return { ok: true, data: data };
      return {
        ok: false,
        code: !res.ok && data && typeof data.error_code === 'string' ? data.error_code : null,
        retry: retrySeconds(res.headers.get('Retry-After'))
      };
    });
  }

  function wait(ms, signal) {
    return new Promise(function (resolve, reject) {
      var t = setTimeout(resolve, ms);
      signal.addEventListener('abort', function () {
        clearTimeout(t);
        reject(new DOMException('aborted', 'AbortError'));
      });
    });
  }

  /** 가짜 응답 (?mock=...) */
  function mockFetch(signal) {
    return wait(MOCK_DELAY, signal).then(function () {
      if (MOCK === '1') {
        return fetch('mock-comment.json', { cache: 'no-store', signal: signal });
      }
      var key = MOCK.toUpperCase();
      var picked = MOCK_ERRORS.filter(function (m) {
        return String(m.status) === key || m.code === key;
      })[0] || MOCK_ERRORS[MOCK_ERRORS.length - 1];
      var headers = picked.retry ? { 'Retry-After': picked.retry } : {};
      var body = picked.code ? JSON.stringify({ error_code: picked.code, message: '가짜 에러' }) : '';
      return new Response(body, { status: picked.status, headers: headers });
    });
  }

  function search(name) {
    if (controller) controller.abort();
    controller = new AbortController();
    var signal = controller.signal;
    var mine = ++seq;

    show('loading');
    var request = MOCK
      ? mockFetch(signal)
      : fetch(API + encodeURIComponent(name), { headers: { Accept: 'application/json' }, signal: signal });

    request
      .then(read)
      .then(function (r) {
        if (mine !== seq) return; // 더 새 요청이 있음
        if (r.ok) render(r.data);
        else showError(r.code, r.retry);
      })
      .catch(function (err) {
        if (mine !== seq || (err && err.name === 'AbortError')) return;
        showError(null, null);
      });
  }

  form.addEventListener('submit', function (ev) {
    ev.preventDefault();
    var name = input.value.trim();
    if (!name) {
      hint.textContent = '닉네임을 입력해 주세요';
      input.setAttribute('aria-invalid', 'true');
      input.focus();
      return;
    }
    hint.textContent = '';
    input.removeAttribute('aria-invalid');
    search(name);
  });

  input.addEventListener('input', function () {
    if (hint.textContent) {
      hint.textContent = '';
      input.removeAttribute('aria-invalid');
    }
  });

  if (MOCK) {
    document.title = '[가짜 응답] ' + document.title;
  }
})();
