package ma.n3awen.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;

/**
 * Règles d'architecture du monolithe modulaire (CDC, section 10 ; ADR 0002).
 * ArchUnit "core" + @Test classiques : fonctionne quelle que soit la version de JUnit.
 * allowEmptyShould(true) : les règles passent tant que les packages sont encore vides.
 */
class ArchitectureTest {

    /** Modules métier : chacun ne touche que ses propres repositories. */
    private static final List<String> MODULES = List.of(
            "donation", "reservation", "matching", "user", "stats", "gamification", "moderation");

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
    void no_module_uses_the_repository_of_another_module() {
        for (String module : MODULES) {
            String[] otherRepositories = MODULES.stream()
                    .filter(other -> !other.equals(module))
                    .map(other -> "..core." + other + ".repository..")
                    .toArray(String[]::new);
            noClasses().that().resideInAPackage("..core." + module + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(otherRepositories)
                    .because("le module " + module + " passe par le service d'un autre module, jamais par son repository")
                    .allowEmptyShould(true)
                    .check(classes);
        }
    }

    @Test
    void shared_code_does_not_depend_on_business_modules() {
        String[] businessModules = MODULES.stream().map(module -> "..core." + module + "..").toArray(String[]::new);
        noClasses().that().resideInAPackage("..core.shared..")
                .should().dependOnClassesThat().resideInAnyPackage(businessModules)
                .because("shared sert tous les modules : il ne doit dépendre d'aucun d'eux")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void controller_endpoints_only_return_dtos_or_standard_types() {
        methods().that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
                .and().arePublic()
                .should(returnOnlyDtosOrStandardTypes())
                .because("les controllers renvoient des DTO, jamais des objets internes")
                .allowEmptyShould(true)
                .check(classes);
    }

    private static ArchCondition<JavaMethod> returnOnlyDtosOrStandardTypes() {
        return new ArchCondition<>("return only DTOs, JDK or Spring types") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaClass type : method.getReturnType().getAllInvolvedRawTypes()) {
                    JavaClass base = type.getBaseComponentType();
                    if (base.isPrimitive()) {
                        continue;
                    }
                    String pkg = base.getPackageName();
                    boolean allowed = pkg.startsWith("java.") || pkg.startsWith("org.springframework.")
                            || pkg.endsWith(".dto") || pkg.endsWith(".shared.api");
                    if (!allowed) {
                        events.add(SimpleConditionEvent.violated(method,
                                method.getFullName() + " renvoie " + base.getName()));
                    }
                }
            }
        };
    }
}
