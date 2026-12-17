package org.stypox.dicio.skills.search

import org.json.JSONArray

/** A button, link or other clickable element that is visible in the panel right now. */
data class Clickable(
    val text: String,
    /** center of its visible part, as a fraction of the panel's width and height */
    val x: Float,
    val y: Float,
)

/**
 * Fork: reads the clickable elements that the user can see in the panel, with their text, so
 * that they can be pressed by voice. Looks into open shadow roots (many cookie banners) and
 * same-origin iframes, skips elements that are hidden or covered by something else (e.g. a page
 * behind a popup), and returns positions in the visual viewport, so zoom and scroll are respected.
 * Cross-origin iframes can't be read from the page.
 */
internal object PageClickables {
    const val SCRIPT = """(function() {
  var SEL = 'a[href],button,input[type=submit],input[type=button],input[type=reset],' +
    'input[type=checkbox],input[type=radio],select,summary,[role=button],[role=link],' +
    '[role=menuitem],[role=tab],[role=option],[role=checkbox],[role=radio],[role=switch],[onclick]';
  var vv = window.visualViewport ||
    { offsetLeft: 0, offsetTop: 0, width: window.innerWidth, height: window.innerHeight };
  var out = [], seen = new Set();

  function clean(t) { return (t || '').replace(/\s+/g, ' ').trim(); }
  function textOf(e) {
    var t = clean(e.innerText);
    if (!t && (e.type === 'submit' || e.type === 'button' || e.type === 'reset')) t = clean(e.value);
    if (!t && e.labels && e.labels.length) t = clean(e.labels[0].innerText);
    if (!t) t = clean(e.getAttribute('aria-label') || e.getAttribute('title') || e.getAttribute('alt'));
    if (!t && e.querySelector) {
      var img = e.querySelector('img[alt],svg[aria-label]');
      if (img) t = clean(img.getAttribute('alt') || img.getAttribute('aria-label'));
    }
    return t.slice(0, 100);
  }
  function topAt(doc, x, y) {
    var t = doc.elementFromPoint(x, y);
    while (t && t.shadowRoot) {
      var u = t.shadowRoot.elementFromPoint(x, y);
      if (!u || u === t) break;
      t = u;
    }
    return t;
  }
  function isOn(e, t) {
    for (; t; t = t.parentNode || t.host) { if (t === e) return true; }
    return false;
  }
  function visit(root, doc, ox, oy) {
    var els = root.querySelectorAll(SEL);
    for (var i = 0; i < els.length; i++) {
      var e = els[i];
      if (seen.has(e)) continue;
      seen.add(e);
      var r = e.getBoundingClientRect();
      var left = Math.max(r.left + ox, vv.offsetLeft), right = Math.min(r.right + ox, vv.offsetLeft + vv.width);
      var top = Math.max(r.top + oy, vv.offsetTop), bottom = Math.min(r.bottom + oy, vv.offsetTop + vv.height);
      if (right - left < 2 || bottom - top < 2) continue;
      var cx = (left + right) / 2, cy = (top + bottom) / 2;
      if (!isOn(e, topAt(doc, cx - ox, cy - oy))) continue; // covered or hidden
      var text = textOf(e);
      if (!text) continue;
      out.push({ t: text, x: (cx - vv.offsetLeft) / vv.width, y: (cy - vv.offsetTop) / vv.height });
    }
    var all = root.querySelectorAll('*');
    for (var j = 0; j < all.length; j++) {
      var n = all[j];
      if (n.shadowRoot) visit(n.shadowRoot, doc, ox, oy);
      if (n.tagName === 'IFRAME') {
        try {
          var d = n.contentDocument;
          if (d) { var fr = n.getBoundingClientRect(); visit(d, d, ox + fr.left, oy + fr.top); }
        } catch (err) { /* cross-origin */ }
      }
    }
  }
  visit(document, document, 0, 0);
  return out;
})()"""

    fun parse(json: String?): List<Clickable> {
        if (json == null || !json.startsWith("[")) return emptyList()
        val array = JSONArray(json)
        return (0 until array.length()).map {
            val o = array.getJSONObject(it)
            Clickable(o.getString("t"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat())
        }
    }
}
