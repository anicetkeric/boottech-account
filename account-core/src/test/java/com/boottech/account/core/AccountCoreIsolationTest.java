/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/** boottech-account section 5, rules 1 and 2. */
class AccountCoreIsolationTest {

    private static JavaClasses core;

    @BeforeAll
    static void importCore() {
        core = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.boottech.account.core");
    }

    @Test
    void coreIsNotEmpty() {
        assertThat(core.size()).isGreaterThan(20);
    }

    @Test
    void coreImportsNoFrameworkOrBoottechClass() {
        noClasses()
                .that()
                .resideInAPackage("com.boottech.account.core..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "org.springframework..",
                        "org.keycloak..",
                        "jakarta.persistence..",
                        "org.hibernate..",
                        "org.springframework.data..",
                        "io.lettuce..",
                        "org.redisson..",
                        "com.boottech.iam..",
                        "com.boottech.core..",
                        "com.boottech.crypto..",
                        "com.boottech.event..",
                        "com.boottech.data..")
                .check(core);
    }

    /**
     * {@code TenantProvisioningPort} is the port name fixed by boottech-account section 2.3 and the brief (Part L1,
     * item 5). It is a name clash with rule 2 in the spec itself, not a product concept: the port is generic. Kept as
     * the only, explicit exception.
     */
    private static final String ALLOWED = "com.boottech.account.core.port.TenantProvisioningPort";

    @Test
    void noProductConceptInAnyClassOrMemberName() {
        Pattern product = Pattern.compile("branch|garage|tenant|gamos", Pattern.CASE_INSENSITIVE);
        List<String> offenders = new ArrayList<>();
        for (JavaClass type : core) {
            check(product, type.getName(), offenders);
            type.getFields().forEach(m -> check(product, type.getName() + "#" + m.getName(), offenders));
            type.getMethods().forEach(m -> check(product, type.getName() + "#" + m.getName(), offenders));
        }
        assertThat(offenders).isEmpty();
    }

    private static void check(Pattern product, String name, List<String> offenders) {
        if (product.matcher(name).find() && !name.startsWith(ALLOWED)) {
            offenders.add(name);
        }
    }
}
