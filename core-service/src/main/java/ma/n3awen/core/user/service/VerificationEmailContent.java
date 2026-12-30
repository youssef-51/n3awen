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
        return new VerificationEmailContent(subject, text, EmailTemplates.html("fr", false, "Bonjour " + EmailTemplates.escape(name) + ",",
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
        return new VerificationEmailContent(subject, text, EmailTemplates.html("ar", true, "مرحبًا " + EmailTemplates.escape(name) + "،",
                "مرحبًا بكم في نعاون! لتفعيل حسابكم، أكّدوا بريدكم الإلكتروني.",
                "تأكيد بريدي الإلكتروني", link,
                "الرابط صالح لمدة 24 ساعة. إذا لم تكونوا أنتم من أنشأ هذا الحساب، تجاهلوا هذه الرسالة."),
                true);
    }
}
