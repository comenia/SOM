package io.github.comenia.som.web

/** 로그인 화면 자동 입력용 스크립트. 사이트별 화면 구조를 몰라도 동작하도록 일반적인 방법을 쓴다. */
object LoginScripts {

    private const val HELPERS = """
          function visible(e){ return !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length); }
          function fields(){
            var pwEl = [].slice.call(document.querySelectorAll('input[type=password]')).filter(visible)[0];
            if (!pwEl) return null;
            var texts = [].slice.call(document.querySelectorAll('input')).filter(function(e){
              var t = (e.getAttribute('type') || 'text').toLowerCase();
              return visible(e) && (t === 'text' || t === 'email' || t === 'tel');
            });
            var before = texts.filter(function(e){ return e.compareDocumentPosition(pwEl) & Node.DOCUMENT_POSITION_FOLLOWING; });
            var idEl = before.length ? before[before.length - 1] : texts[0];
            return idEl ? {id: idEl, pw: pwEl} : null;
          }
    """

    /**
     * 키 입력 로그인 준비: 아이디·비밀번호 칸을 비우고, "로그인 상태 유지"를 켠다.
     * 결과: "OK", "NO_FORM"
     */
    fun prepareTyping(): String = """
        (function(){
          $HELPERS
          var f = fields(); if (!f) return 'NO_FORM';
          [f.id, f.pw].forEach(function(el){
            var d = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value');
            if (d && d.set) d.set.call(el, ''); else el.value = '';
            el.dispatchEvent(new Event('input', {bubbles:true}));
          });
          [].slice.call(document.querySelectorAll('input[type=checkbox]')).forEach(function(c){
            var lab = c.id ? document.querySelector('label[for="' + c.id + '"]') : null;
            var text = ((lab && lab.innerText) || (c.parentElement && c.parentElement.innerText) || '') + ' ' + (c.id || '') + ' ' + (c.name || '');
            if (/상태\s*유지|keep|nvlong/i.test(text) && !c.checked) { (lab || c).click(); }
          });
          return 'OK';
        })();
    """.trimIndent()

    /**
     * 새로 뜬 로그인 칸이면 아이디를 넣고 "로그인 상태 유지"를 켠 뒤 비밀번호 칸에 커서를 둔다 (비밀번호는 사장님이 입력).
     * 한 번 처리한 칸은 표시해 두어 다시 건드리지 않는다 (사장님 입력 방해 안 함).
     * 결과: "NEW"(새 칸 처리함), "SAME"(이미 처리한 칸), "NO_FORM"
     */
    fun fillIdForNewForm(loginId: String): String = """
        (function(id){
          $HELPERS
          var f = fields(); if (!f) return 'NO_FORM';
          if (f.pw.getAttribute('data-som-filled')) return 'SAME';
          f.pw.setAttribute('data-som-filled', '1');
          [].slice.call(document.querySelectorAll('input[type=checkbox]')).forEach(function(c){
            var lab = c.id ? document.querySelector('label[for="' + c.id + '"]') : null;
            var text = ((lab && lab.innerText) || (c.parentElement && c.parentElement.innerText) || '') + ' ' + (c.id || '') + ' ' + (c.name || '');
            if (/상태\s*유지|keep|nvlong/i.test(text) && !c.checked) { (lab || c).click(); }
          });
          if (f.id.value !== id) {
            var d = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(f.id), 'value');
            if (d && d.set) d.set.call(f.id, id); else f.id.value = id;
            f.id.dispatchEvent(new Event('input', {bubbles:true}));
            f.id.dispatchEvent(new Event('change', {bubbles:true}));
          }
          setTimeout(function(){ f.pw.focus(); }, 200);
          return 'NEW';
        })(${WebSession.q(loginId)});
    """.trimIndent()

    /** 아이디(which="id") 또는 비밀번호(which="pw") 칸에 포커스. 결과: 칸의 현재 글자 수, 없으면 -1 */
    fun focusField(which: String): String = """
        (function(){
          $HELPERS
          var f = fields(); if (!f) return -1;
          var el = f[${WebSession.q(which)}];
          el.focus(); el.click();
          return (el.value || '').length;
        })();
    """.trimIndent()

    /**
     * 화면에 보이는 버튼·링크 중 글자가 [texts] 중 하나와 같은 것을 누른다 (본인인증 안내 "다음에 할게요" 등).
     * 결과: "CLICKED", "NONE"
     */
    fun clickText(texts: List<String>): String = """
        (function(texts){
          function visible(e){ return !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length); }
          var all = [].slice.call(document.querySelectorAll('button, a, [role=button], span, div, p'));
          var hits = all.filter(function(e){
            return visible(e) && texts.indexOf((e.innerText || '').replace(/\s+/g, ' ').trim()) >= 0;
          });
          // 글자를 감싼 가장 안쪽 요소 대신 눌리는 바깥 요소(button/a)가 있으면 그것을 누른다
          var el = hits.filter(function(e){ return !hits.some(function(o){ return o !== e && e.contains(o); }); })[0];
          if (!el) return 'NONE';
          var target = el.closest('button, a, [role=button]') || el;
          target.click();
          return 'CLICKED';
        })(${org.json.JSONArray(texts)});
    """.trimIndent()

    /** 로그인 버튼 누르기. 결과: "SUBMITTED", "NO_BUTTON" */
    fun submit(): String = """
        (function(){
          $HELPERS
          var f = fields();
          var scope = (f && f.pw.form) || document;
          var btn = scope.querySelector('button[type=submit], input[type=submit]');
          if (!btn) {
            btn = [].slice.call(document.querySelectorAll('button, a, div[role=button]')).filter(function(b){
              return visible(b) && /^\s*로그인\s*$/.test(b.innerText || b.value || '');
            })[0];
          }
          if (!btn) return 'NO_BUTTON';
          setTimeout(function(){ btn.click(); }, 300);
          return 'SUBMITTED';
        })();
    """.trimIndent()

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
