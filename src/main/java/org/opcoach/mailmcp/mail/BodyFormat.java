package org.opcoach.mailmcp.mail;

public enum BodyFormat {
    TEXT, HTML, BOTH;

    public boolean includesText() { return this != HTML; }
    public boolean includesHtml() { return this != TEXT; }
}
