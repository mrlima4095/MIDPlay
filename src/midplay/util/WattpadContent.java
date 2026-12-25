package midplay.util;

import java.util.Vector;

/** Parses Wattpad chapter HTML into renderable blocks (paragraphs and images). */
public final class WattpadContent {
  public static final int TYPE_TEXT = 0;
  public static final int TYPE_IMAGE = 1;

  public static final class Block {
    public int type;
    public String text;
    public String paragraphId;
    public String imageUrl;

    public Block(int type) {
      this.type = type;
      this.text = "";
      this.paragraphId = "";
      this.imageUrl = "";
    }
  }

  private WattpadContent() {}

  public static Vector parseBlocks(String html) {
    Vector blocks = new Vector();
    if (html == null || html.length() == 0) {
      return blocks;
    }
    int i = 0;
    int len = html.length();
    while (i < len) {
      int lt = html.indexOf('<', i);
      if (lt < 0) {
        addTextBlock(blocks, HtmlText.toText(html.substring(i)), "");
        break;
      }
      if (lt > i) {
        addTextBlock(blocks, HtmlText.toText(html.substring(i, lt)), "");
      }
      int gt = html.indexOf('>', lt);
      if (gt < 0) {
        break;
      }
      String tag = html.substring(lt + 1, gt);
      String lower = tag.toLowerCase();
      if (startsWithTag(lower, "p")) {
        String attrs = tagAttrs(tag);
        String pid = attr(attrs, "data-p-id");
        int end = indexOfCloseTag(html, "p", gt + 1);
        String inner = end < 0 ? html.substring(gt + 1) : html.substring(gt + 1, end);
        parseParagraphInner(blocks, inner, pid);
        i = end < 0 ? len : skipCloseTag(html, "p", end);
      } else if (startsWithTag(lower, "img")) {
        String src = attr(tagAttrs(tag), "src");
        if (src != null && src.length() > 0) {
          Block b = new Block(TYPE_IMAGE);
          b.imageUrl = decodeBasicEntities(src.trim());
          blocks.addElement(b);
        }
        i = gt + 1;
      } else if (startsWithTag(lower, "br")) {
        addTextBlock(blocks, "\n", "");
        i = gt + 1;
      } else {
        i = gt + 1;
      }
    }
    return mergeTextBlocks(blocks);
  }

  private static void parseParagraphInner(Vector blocks, String inner, String paragraphId) {
    if (inner == null) return;
    String lower = inner.toLowerCase();
    if (lower.indexOf("<img") >= 0) {
      int i = 0;
      while (i < inner.length()) {
        int lt = inner.indexOf('<', i);
        if (lt < 0) {
          addTextBlock(blocks, HtmlText.toText(inner.substring(i)), paragraphId);
          break;
        }
        if (lt > i) {
          addTextBlock(blocks, HtmlText.toText(inner.substring(i, lt)), paragraphId);
        }
        int gt = inner.indexOf('>', lt);
        if (gt < 0) break;
        String tag = inner.substring(lt + 1, gt);
        String tl = tag.toLowerCase();
        if (startsWithTag(tl, "img")) {
          String src = attr(tagAttrs(tag), "src");
          if (src != null && src.length() > 0) {
            Block b = new Block(TYPE_IMAGE);
            b.imageUrl = decodeBasicEntities(src.trim());
            b.paragraphId = paragraphId == null ? "" : paragraphId;
            blocks.addElement(b);
          }
        } else if (startsWithTag(tl, "br")) {
          addTextBlock(blocks, "\n", paragraphId);
        }
        i = gt + 1;
      }
      return;
    }
    String text = HtmlText.toText(inner);
    addTextBlock(blocks, text, paragraphId);
  }

  private static void addTextBlock(Vector blocks, String text, String paragraphId) {
    if (text == null) return;
    // keep blank lines as separators but avoid empty noise
    if (text.length() == 0) return;
    Block b = new Block(TYPE_TEXT);
    b.text = text;
    b.paragraphId = paragraphId == null ? "" : paragraphId;
    blocks.addElement(b);
  }

  private static Vector mergeTextBlocks(Vector blocks) {
    Vector out = new Vector();
    for (int i = 0; i < blocks.size(); i++) {
      Block b = (Block) blocks.elementAt(i);
      if (b.type == TYPE_TEXT) {
        if (b.text == null || b.text.trim().length() == 0) continue;
        // do not merge different paragraphIds because comments are per-paragraph
        if (out.size() > 0) {
          Block last = (Block) out.elementAt(out.size() - 1);
          if (last.type == TYPE_TEXT && eq(last.paragraphId, b.paragraphId)) {
            last.text = last.text + "\n\n" + b.text;
            continue;
          }
        }
      }
      out.addElement(b);
    }
    return out;
  }

  private static boolean eq(String a, String b) {
    if (a == null) return b == null;
    return a.equals(b);
  }

  private static boolean startsWithTag(String lowerTag, String name) {
    if (!lowerTag.startsWith(name)) return false;
    if (lowerTag.length() == name.length()) return true;
    char c = lowerTag.charAt(name.length());
    return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '/' ;
  }

  private static String tagAttrs(String tag) {
    int sp = -1;
    for (int i = 0; i < tag.length(); i++) {
      char c = tag.charAt(i);
      if (c == ' ' || c == '\t' || c == '\r' || c == '\n') { sp = i; break; }
    }
    if (sp < 0) return "";
    return tag.substring(sp + 1);
  }

  private static String attr(String attrs, String name) {
    if (attrs == null) return "";
    String lower = attrs.toLowerCase();
    String needle = name.toLowerCase();
    int i = 0;
    while (i < lower.length()) {
      int p = lower.indexOf(needle, i);
      if (p < 0) return "";
      // basic boundary check
      boolean okBefore = (p == 0) || !isNameChar(lower.charAt(p - 1));
      int after = p + needle.length();
      // skip spaces
      int j = after;
      while (j < lower.length() && isWs(lower.charAt(j))) j++;
      if (okBefore && j < lower.length() && lower.charAt(j) == '=') {
        j++;
        while (j < attrs.length() && isWs(attrs.charAt(j))) j++;
        if (j >= attrs.length()) return "";
        char q = attrs.charAt(j);
        if (q == '"' || q == '\'') {
          int end = attrs.indexOf(q, j + 1);
          return end < 0 ? attrs.substring(j + 1) : attrs.substring(j + 1, end);
        }
        int end = j;
        while (end < attrs.length() && !isWs(attrs.charAt(end)) && attrs.charAt(end) != '>') end++;
        return attrs.substring(j, end);
      }
      i = p + needle.length();
    }
    return "";
  }

  private static boolean isWs(char c) {
    return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\f';
  }

  private static boolean isNameChar(char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
  }

  private static int indexOfCloseTag(String html, String name, int from) {
    String needle = "</" + name;
    String lower = html.toLowerCase();
    int i = from;
    while (i < lower.length()) {
      int p = lower.indexOf(needle, i);
      if (p < 0) return -1;
      int j = p + needle.length();
      if (j < lower.length()) {
        char c = lower.charAt(j);
        if (c == '>' || isWs(c)) return p;
      } else {
        return p;
      }
      i = p + 1;
    }
    return -1;
  }

  private static int skipCloseTag(String html, String name, int pos) {
    int gt = html.indexOf('>', pos);
    return gt < 0 ? html.length() : gt + 1;
  }

  private static String decodeBasicEntities(String s) {
    if (s == null) return "";
    String r = replace(s, "&amp;", "&");
    r = replace(r, "&quot;", "\"");
    r = replace(r, "&#39;", "'");
    r = replace(r, "&lt;", "<");
    r = replace(r, "&gt;", ">");
    return r;
  }

  private static String replace(String s, String from, String to) {
    if (s == null) return "";
    int p = s.indexOf(from);
    if (p < 0) return s;
    StringBuffer sb = new StringBuffer();
    int i = 0;
    while (p >= 0) {
      sb.append(s.substring(i, p));
      sb.append(to);
      i = p + from.length();
      p = s.indexOf(from, i);
    }
    sb.append(s.substring(i));
    return sb.toString();
  }
}
