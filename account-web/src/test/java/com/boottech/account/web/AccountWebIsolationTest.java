/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/** boottech-account section 5, rules 2 and 4, and D16 (no advice in the library), for account-web. */
class AccountWebIsolationTest {

    private static final JavaClasses WEB = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.boottech.account.web");

    @Test
    void noProductConceptInAnyClassOrMemberName() {
        Pattern product = Pattern.compile("branch|garage|tenant|gamos", Pattern.CASE_INSENSITIVE);
        List<String> offenders = new ArrayList<>();
        for (JavaClass type : WEB) {
            List<String> names = new ArrayList<>(List.of(type.getName()));
            type.getFields().forEach(f -> names.add(type.getName() + "#" + f.getName()));
            type.getMethods().forEach(m -> names.add(type.getName() + "#" + m.getName()));
            names.stream().filter(n -> product.matcher(n).find()).forEach(offenders::add);
        }
        assertThat(WEB.size()).isGreaterThan(5);
        assertThat(offenders).isEmpty();
    }

    @Test
    void shipsNoControllerAdviceAndNeverReadsTheSharedSecret() {
        noClasses()
                .should()
                .beAnnotatedWith("org.springframework.web.bind.annotation.ControllerAdvice")
                .orShould()
                .beAnnotatedWith("org.springframework.web.bind.annotation.RestControllerAdvice")
                .orShould()
                .dependOnClassesThat()
                .haveFullyQualifiedName("com.boottech.core.constant.AppConstant")
                .check(WEB);
    }
}
