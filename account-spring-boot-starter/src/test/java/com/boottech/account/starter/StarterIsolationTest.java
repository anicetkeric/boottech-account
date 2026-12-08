/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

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

/** boottech-account section 5, rules 2 and 4, for the starter. */
class StarterIsolationTest {

    private static final JavaClasses STARTER = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.boottech.account.starter");

    @Test
    void noProductConceptInAnyClassOrMemberName() {
        Pattern product = Pattern.compile("branch|garage|tenant|gamos", Pattern.CASE_INSENSITIVE);
        List<String> offenders = new ArrayList<>();
        for (JavaClass type : STARTER) {
            check(product, type.getName(), offenders);
            type.getFields().forEach(f -> check(product, type.getName() + "#" + f.getName(), offenders));
            type.getMethods().forEach(m -> check(product, type.getName() + "#" + m.getName(), offenders));
        }
        assertThat(STARTER.size()).isGreaterThan(5);
        assertThat(offenders).isEmpty();
    }

    @Test
    void neverReadsTheSharedTokenConstant() {
        noClasses()
                .should()
                .dependOnClassesThat()
                .haveFullyQualifiedName("com.boottech.core.constant.AppConstant")
                .allowEmptyShould(true)
                .check(STARTER);
    }

    private static void check(Pattern product, String name, List<String> offenders) {
        if (product.matcher(name).find()) {
            offenders.add(name);
        }
    }
}
