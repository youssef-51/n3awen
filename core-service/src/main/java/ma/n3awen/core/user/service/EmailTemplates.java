package ma.n3awen.core.user.service;

/** Gabarit HTML commun aux emails : un message, un bouton, la validité du lien et le lien en clair. */
final class EmailTemplates {

    private EmailTemplates() {
    }

    static String html(String lang, boolean rtl, String greeting, String intro, String button, String link,
                       String footer) {
        String url = escape(link);
        return "<!DOCTYPE html><html lang=\"" + lang + "\" dir=\"" + (rtl ? "rtl" : "ltr") + "\"><body "
                + "style=\"font-family:Arial,sans-serif;color:#1f2937;max-width:480px;margin:0 auto;padding:16px\">"
                + "<p style=\"font-size:18px\"><strong>" + greeting + "</strong></p>"
                + "<p>" + intro + "</p>"
                + "<p style=\"margin:24px 0\"><a href=\"" + url + "\" style=\"background:#0f7a5a;color:#ffffff;"
                + "padding:12px 24px;border-radius:24px;text-decoration:none;font-weight:bold\">" + button + "</a></p>"
                + "<p style=\"font-size:13px;color:#6b7280\">" + footer + "</p>"
                + "<p style=\"font-size:13px;color:#6b7280;word-break:break-all\">" + url + "</p>"
                + "</body></html>";
    }

    static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
