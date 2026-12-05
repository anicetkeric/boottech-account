/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import static org.assertj.core.api.Assertions.assertThat;

/** boottech-account section 5, rule 2, for account-jpa: classes, members and the DDL. */
class AccountJpaIsolationTest {

    private static final Pattern PRODUCT = Pattern.compile("branch|garage|tenant|gamos", Pattern.CASE_INSENSITIVE);

    @Test
    void noProductConceptInAnyClassOrMemberName() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.boottech.account.jpa");
        List<String> offenders = new ArrayList<>();
        for (JavaClass type : classes) {
            check(type.getName(), offenders);
            type.getFields().forEach(f -> check(type.getName() + "#" + f.getName(), offenders));
            type.getMethods().forEach(m -> check(type.getName() + "#" + m.getName(), offenders));
        }
        assertThat(classes.size()).isGreaterThanOrEqualTo(3);
        assertThat(offenders).isEmpty();
    }

    @Test
    void theTableHasNoProductColumnAndNoClearEmail() throws IOException {
        try (InputStream ddl = getClass()
                .getResourceAsStream("/db/changelog/boottech-account/ddl/001_create_account_verification.sql")) {
            assertThat(ddl).isNotNull();
            String sql = new String(ddl.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(PRODUCT.matcher(sql).find()).isFalse();
            assertThat(sql).doesNotContainPattern("(?m)^\\s*email\\s");
        }
    }

    private static void check(String name, List<String> offenders) {
        if (PRODUCT.matcher(name).find()) {
            offenders.add(name);
        }
    }
}
