package com.petgrooming.pet_system.architecture;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 分層規則：以測試把關，避免新程式碼破壞分層。
 */
class LayeringRulesTest {

    private static final String BASE = "com.petgrooming.pet_system";

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(BASE);
    }

    @Test
    void controllersDoNotAccessRepositoriesDirectly() {
        noClasses().that().resideInAPackage(BASE + ".controller..")
                .should().dependOnClassesThat().resideInAPackage(BASE + ".repository..")
                .because("Controller 應透過 Service 存取資料")
                .check(classes);
    }

    @Test
    void servicesDoNotDependOnControllers() {
        noClasses().that().resideInAPackage(BASE + ".service..")
                .should().dependOnClassesThat().resideInAPackage(BASE + ".controller..")
                .check(classes);
    }

    @Test
    void repositoriesDoNotDependOnServicesOrControllers() {
        noClasses().that().resideInAPackage(BASE + ".repository..")
                .should().dependOnClassesThat().resideInAnyPackage(BASE + ".service..", BASE + ".controller..")
                .check(classes);
    }

    @Test
    void entitiesDoNotDependOnUpperLayers() {
        noClasses().that().resideInAPackage(BASE + ".model..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        BASE + ".dto..", BASE + ".service..", BASE + ".controller..")
                .check(classes);
    }

    /**
     * Controller 參數若直接用實體，Spring 會拿請求參數填進實體的欄位（例如偽造 role=ADMIN）。
     * 只有標了 @CurrentUser 的例外：那是由 CurrentUserArgumentResolver 從資料庫查出來的。
     */
    @Test
    void controllersDoNotBindRequestParametersToEntities() {
        List<String> violations = new ArrayList<>();
        for (JavaClass type : classes) {
            if (!type.getPackageName().startsWith(BASE + ".controller")) {
                continue;
            }
            for (Method method : type.reflect().getDeclaredMethods()) {
                if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    continue;
                }
                for (Parameter parameter : method.getParameters()) {
                    if (parameter.getType().getPackageName().startsWith(BASE + ".model")
                            && !parameter.isAnnotationPresent(CurrentUser.class)) {
                        violations.add(type.getSimpleName() + "." + method.getName() + " 的 " + parameter.getType().getSimpleName());
                    }
                }
            }
        }
        assertThat(violations).isEmpty();
    }
}
