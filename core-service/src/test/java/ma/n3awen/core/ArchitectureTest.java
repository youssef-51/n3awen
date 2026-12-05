package ma.n3awen.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Règles d'architecture du monolithe modulaire (CDC, section 10 ; ADR 0002).
 * ArchUnit "core" + @Test classiques : fonctionne quelle que soit la version de JUnit.
 * allowEmptyShould(true) : les règles passent tant que les packages sont encore vides.
 */
class ArchitectureTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("ma.n3awen.core");
    }

    @Test
    void controllers_do_not_use_repositories() {
        noClasses().that().resideInAPackage("..controller..")
                .should().dependOnClassesThat().resideInAPackage("..repository..")
                .because("un controller n'appelle que son service")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void controllers_do_not_expose_entities() {
        noClasses().that().resideInAPackage("..controller..")
                .should().dependOnClassesThat().resideInAPackage("..entity..")
                .because("les controllers reçoivent et renvoient des DTO")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void reservation_does_not_use_other_repositories() {
        noClasses().that().resideInAPackage("..core.reservation..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "..core.donation.repository..",
                        "..core.user.repository..",
                        "..core.gamification.repository..")
                .because("un module passe par le service d'un autre module, jamais par son repository")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void donation_does_not_use_other_repositories() {
        noClasses().that().resideInAPackage("..core.donation..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "..core.reservation.repository..",
                        "..core.user.repository..",
                        "..core.matching.repository..")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void matching_does_not_use_other_repositories() {
        noClasses().that().resideInAPackage("..core.matching..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "..core.donation.repository..",
                        "..core.reservation.repository..",
                        "..core.user.repository..")
                .because("matching lit les associations avec sa propre requête SQL et ne passe pas par les repositories des autres modules")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void user_does_not_use_matching_repository() {
        noClasses().that().resideInAPackage("..core.user..")
                .should().dependOnClassesThat().resideInAPackage("..core.matching.repository..")
                .because("un module appelle le service d'un autre module, jamais son repository")
                .allowEmptyShould(true)
                .check(classes);
    }
}
