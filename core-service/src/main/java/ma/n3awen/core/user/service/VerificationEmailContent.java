package ma.n3awen.core.user.service;

/** Texte de l'email de confirmation d'adresse, en français ou en arabe selon la langue du compte. */
record VerificationEmailContent(String subject, String text, String html, boolean rtl) {

    static VerificationEmailContent of(String locale, String name, String link) {
        return "ar".equals(locale) ? arabic(name, link) : french(name, link);
    }

    private static VerificationEmailContent french(String name, String link) {
        String subject = "Confirmez votre adresse email - N3awen";
        String text = "Bonjour " + name + ",\n\n"
                + "Bienvenue sur N3awen ! Pour activer votre compte, confirmez votre adresse email en ouvrant ce lien :\n\n"
                + link + "\n\n"
                + "Ce lien est valable 24 heures. Si vous n'êtes pas à l'origine de cette inscription, ignorez ce message.\n\n"
                + "L'équipe N3awen";
        return new VerificationEmailContent(subject, text, html("fr", false, "Bonjour " + escape(name) + ",",
                "Bienvenue sur N3awen ! Pour activer votre compte, confirmez votre adresse email.",
                "Confirmer mon adresse", link,
                "Ce lien est valable 24 heures. Si vous n'êtes pas à l'origine de cette inscription, ignorez ce message."),
                false);
    }

    private static VerificationEmailContent arabic(String name, String link) {
        String subject = "أكّدوا بريدكم الإلكتروني - نعاون";
        String text = "مرحبًا " + name + "،\n\n"
                + "مرحبًا بكم في نعاون! لتفعيل حسابكم، أكّدوا بريدكم الإلكتروني بفتح هذا الرابط:\n\n"
                + link + "\n\n"
                + "الرابط صالح لمدة 24 ساعة. إذا لم تكونوا أنتم من أنشأ هذا الحساب، تجاهلوا هذه الرسالة.\n\n"
                + "فريق نعاون";
        return new VerificationEmailContent(subject, text, html("ar", true, "مرحبًا " + escape(name) + "،",
                "مرحبًا بكم في نعاون! لتفعيل حسابكم، أكّدوا بريدكم الإلكتروني.",
                "تأكيد بريدي الإلكتروني", link,
                "الرابط صالح لمدة 24 ساعة. إذا لم تكونوا أنتم من أنشأ هذا الحساب، تجاهلوا هذه الرسالة."),
                true);
    }

    private static String html(String lang, boolean rtl, String greeting, String intro, String button, String link,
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

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
