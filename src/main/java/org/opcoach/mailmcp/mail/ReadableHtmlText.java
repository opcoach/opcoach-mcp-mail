package org.opcoach.mailmcp.mail;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeVisitor;
import org.jsoup.select.Selector;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local DOM interpretation only: no browser, script execution or network connection. */
final class ReadableHtmlText {
    private static final Set<String> BLOCKS = Set.of("p", "div", "section", "article", "header", "footer",
            "address", "blockquote", "pre", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "dl");
    // These patterns interpret basic CSS declarations, never remove HTML tags.
    private static final Pattern CSS_RULE = Pattern.compile("([^{}]+)\\{([^{}]*)}");
    private static final Pattern CSS_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);

    String convert(String html) {
        Document document = Jsoup.parse(html);
        removeHidden(document);
        document.select("head,script,style,template,noscript,iframe,object").remove();
        StringBuilder text = new StringBuilder();
        document.body().traverse(new NodeVisitor() {
            @Override
            public void head(Node node, int depth) {
                if (node instanceof TextNode value) {
                    appendText(text, value.getWholeText());
                } else if (node instanceof Element element) {
                    String tag = element.normalName();
                    if (BLOCKS.contains(tag)) line(text, true);
                    else if (tag.equals("tr") || tag.equals("br") || tag.equals("dt") || tag.equals("dd")) line(text, false);
                    else if (tag.equals("li")) {
                        line(text, false);
                        text.append("- ");
                    } else if ((tag.equals("td") || tag.equals("th")) && hasPreviousCell(element)) {
                        trimSpaces(text);
                        text.append(" | ");
                    }
                }
            }

            @Override
            public void tail(Node node, int depth) {
                if (node instanceof Element element) {
                    String tag = element.normalName();
                    if (BLOCKS.contains(tag)) line(text, true);
                    else if (tag.equals("tr") || tag.equals("li") || tag.equals("dt") || tag.equals("dd")) line(text, false);
                }
            }
        });
        return text.toString().strip();
    }

    private static void removeHidden(Document document) {
        for (Element style : document.select("style")) {
            Matcher rules = CSS_RULE.matcher(CSS_COMMENT.matcher(style.data()).replaceAll(""));
            while (rules.find()) {
                String selector = rules.group(1).trim();
                if (!selector.startsWith("@") && hiddenStyle(rules.group(2))) {
                    try {
                        // Snapshot before removal; unsupported CSS selectors are not evaluated.
                        for (Element element : new ArrayList<>(document.select(selector))) element.remove();
                    } catch (Selector.SelectorParseException ignored) {
                        // A mail stylesheet may contain browser-only selectors.
                    }
                }
            }
        }
        for (Element element : new ArrayList<>(document.getAllElements())) {
            if (element.hasAttr("hidden") || hiddenStyle(element.attr("style"))) element.remove();
        }
    }

    private static boolean hiddenStyle(String declarations) {
        for (String declaration : CSS_COMMENT.matcher(declarations).replaceAll("").split(";")) {
            int colon = declaration.indexOf(':');
            if (colon < 0) continue;
            String name = declaration.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = declaration.substring(colon + 1).replace("!important", "").trim().toLowerCase(Locale.ROOT);
            if (name.equals("display") && value.equals("none")
                    || name.equals("visibility") && (value.equals("hidden") || value.equals("collapse"))) return true;
        }
        return false;
    }

    private static boolean hasPreviousCell(Element element) {
        for (Element previous = element.previousElementSibling(); previous != null; previous = previous.previousElementSibling()) {
            if (previous.normalName().equals("td") || previous.normalName().equals("th")) return true;
        }
        return false;
    }

    private static void appendText(StringBuilder target, String value) {
        value.codePoints().forEach(codePoint -> {
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
                if (!target.isEmpty() && !Character.isWhitespace(target.charAt(target.length() - 1))) target.append(' ');
            } else if (codePoint != 0x200B && codePoint != 0xFEFF) {
                target.appendCodePoint(codePoint);
            }
        });
    }

    private static void trimSpaces(StringBuilder value) {
        while (!value.isEmpty() && value.charAt(value.length() - 1) == ' ') value.setLength(value.length() - 1);
    }

    private static void line(StringBuilder value, boolean paragraph) {
        trimSpaces(value);
        if (value.isEmpty()) return;
        int existing = 0;
        for (int i = value.length() - 1; i >= 0 && value.charAt(i) == '\n'; i--) existing++;
        for (int i = existing; i < (paragraph ? 2 : 1); i++) value.append('\n');
    }
}
