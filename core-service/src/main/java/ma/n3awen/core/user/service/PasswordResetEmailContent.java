package ma.n3awen.core.user.service;

/** Texte de l'email « mot de passe oublié », en français ou en arabe selon la langue du compte. */
record PasswordResetEmailContent(String subject, String text, String html, boolean rtl) {

    static PasswordResetEmailContent of(String locale, String name, String link) {
        return "ar".equals(locale) ? arabic(name, link) : french(name, link);
    }

    private static PasswordResetEmailContent french(String name, String link) {
        String subject = "Réinitialisez votre mot de passe - N3awen";
        String text = "Bonjour " + name + ",\n\n"
                + "Vous avez demandé à choisir un nouveau mot de passe. Ouvrez ce lien pour le faire :\n\n"
                + link + "\n\n"
                + "Ce lien est valable 1 heure et ne peut servir qu'une fois. Si vous n'êtes pas à l'origine de cette "
                + "demande, ignorez ce message : votre mot de passe actuel reste inchangé.\n\n"
                + "L'équipe N3awen";
        return new PasswordResetEmailContent(subject, text, EmailTemplates.html("fr", false,
                "Bonjour " + EmailTemplates.escape(name) + ",",
                "Vous avez demandé à choisir un nouveau mot de passe.",
                "Choisir un nouveau mot de passe", link,
                "Ce lien est valable 1 heure et ne peut servir qu'une fois. Si vous n'êtes pas à l'origine de cette "
                        + "demande, ignorez ce message : votre mot de passe actuel reste inchangé."),
                false);
    }

    private static PasswordResetEmailContent arabic(String name, String link) {
        String subject = "إعادة تعيين كلمة المرور - نعاون";
        String text = "مرحبًا " + name + "،\n\n"
                + "لقد طلبتم اختيار كلمة مرور جديدة. افتحوا هذا الرابط للقيام بذلك:\n\n"
                + link + "\n\n"
                + "الرابط صالح لمدة ساعة واحدة ويُستعمل مرة واحدة فقط. إذا لم تكونوا أنتم من قدّم هذا الطلب، "
                + "تجاهلوا هذه الرسالة: كلمة مروركم الحالية لم تتغيّر.\n\n"
                + "فريق نعاون";
        return new PasswordResetEmailContent(subject, text, EmailTemplates.html("ar", true,
                "مرحبًا " + EmailTemplates.escape(name) + "،",
                "لقد طلبتم اختيار كلمة مرور جديدة.",
                "اختيار كلمة مرور جديدة", link,
                "الرابط صالح لمدة ساعة واحدة ويُستعمل مرة واحدة فقط. إذا لم تكونوا أنتم من قدّم هذا الطلب، "
                        + "تجاهلوا هذه الرسالة: كلمة مروركم الحالية لم تتغيّر."),
                true);
    }
}
