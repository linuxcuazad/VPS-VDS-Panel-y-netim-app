const term = new Terminal({fontSize:13,cursorBlink:true,theme:{background:'#101821',foreground:'#bdebd7'}});
term.open(document.getElementById('term'));
function fit() {
  const box = term.element.querySelector('.xterm-screen').getBoundingClientRect();
  if (!box.width || !box.height) return;
  term.resize(Math.max(10,Math.floor(innerWidth/(box.width/term.cols))),Math.max(3,Math.floor(innerHeight/(box.height/term.rows))));
  Bridge.size(term.cols,term.rows);
}
new ResizeObserver(fit).observe(document.body);
term.onData(data=>Bridge.input(data));
window.receive = encoded=>term.write(Uint8Array.from(atob(encoded),c=>c.charCodeAt(0)));
term.focus();
