package io.github.comenia.som.web

/** 로그인 화면 자동 입력용 스크립트. 사이트별 화면 구조를 몰라도 동작하도록 일반적인 방법을 쓴다. */
object LoginScripts {

    /**
     * 비밀번호 칸과 그 앞의 아이디 칸을 찾아 값을 넣고 로그인 버튼을 누른다.
     * React 등에서 입력이 인식되도록 값 setter 와 input/change 이벤트를 사용한다.
     * 비밀번호 칸 뒤에 다른 입력칸(보안문자 등)이 있으면 채우기만 하고 제출하지 않는다.
     * [password] 가 null 이면 아이디만 넣고 비밀번호 칸에 커서를 둔다 (사장님이 직접 입력).
     * 결과: "SUBMITTED", "FILLED"(사장님이 나머지 입력 후 직접 로그인), "NO_FORM"
     */
    fun fillAndSubmit(loginId: String, password: String?): String = """
        (function(id, pw){
          function visible(e){ return !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length); }
          function setVal(el, v){
            var proto = Object.getPrototypeOf(el);
            var desc = Object.getOwnPropertyDescriptor(proto, 'value');
            if (desc && desc.set) desc.set.call(el, v); else el.value = v;
            el.dispatchEvent(new Event('input', {bubbles:true}));
            el.dispatchEvent(new Event('change', {bubbles:true}));
          }
          var pwEl = [].slice.call(document.querySelectorAll('input[type=password]')).filter(visible)[0];
          if (!pwEl) return 'NO_FORM';
          var texts = [].slice.call(document.querySelectorAll('input')).filter(function(e){
            var t = (e.getAttribute('type') || 'text').toLowerCase();
            return visible(e) && (t === 'text' || t === 'email' || t === 'tel');
          });
          var before = texts.filter(function(e){
            return e.compareDocumentPosition(pwEl) & Node.DOCUMENT_POSITION_FOLLOWING;
          });
          var idEl = before.length ? before[before.length - 1] : texts[0];
          if (!idEl) return 'NO_FORM';
          idEl.focus(); setVal(idEl, id);
          if (pw === null) { pwEl.focus(); return 'FILLED'; }
          pwEl.focus(); setVal(pwEl, pw);
          var after = texts.filter(function(e){
            return pwEl.compareDocumentPosition(e) & Node.DOCUMENT_POSITION_FOLLOWING;
          });
          if (after.length) { after[0].focus(); return 'FILLED'; }
          var scope = pwEl.form || document;
          var btn = scope.querySelector('button[type=submit], input[type=submit]');
          if (!btn) {
            btn = [].slice.call(document.querySelectorAll('button, a, div[role=button]')).filter(function(b){
              return visible(b) && /^\s*로그인\s*$/.test(b.innerText || b.value || '');
            })[0];
          }
          if (!btn) return 'FILLED';
          setTimeout(function(){ btn.click(); }, 300);
          return 'SUBMITTED';
        })(${WebSession.q(loginId)}, ${password?.let { WebSession.q(it) } ?: "null"});
    """.trimIndent()
}
