/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/** Package layout of account-core: no cycle, the data and settings packages depend on nothing else. */
class AccountCorePackagesTest {

    private static final JavaClasses CORE = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.boottech.account.core");

    @Test
    void noClassStaysInTheRootPackage() {
        noClasses().should().resideInAPackage("com.boottech.account.core").check(CORE);
    }

    @Test
    void packagesAreFreeOfCycles() {
        slices().matching("com.boottech.account.core.(*)..")
                .should()
                .beFreeOfCycles()
                .check(CORE);
    }

    @Test
    void leafPackagesDependOnNoOtherCorePackage() {
        for (String leaf : new String[] {"model", "settings", "crypto", "error"}) {
            String own = "com.boottech.account.core." + leaf + "..";
            classes()
                    .that()
                    .resideInAPackage(own)
                    .should()
                    .onlyDependOnClassesThat(resideOutsideOfPackage("com.boottech.account.core..")
                            .or(resideInAPackage(own)))
                    .check(CORE);
        }
    }

    @Test
    void onlyTheServiceUsesTheTokenAndTheService() {
        noClasses()
                .that()
                .resideOutsideOfPackages("com.boottech.account.core.service..", "com.boottech.account.core.token..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("com.boottech.account.core.service..", "com.boottech.account.core.token..")
                .check(CORE);
    }
}
