package net.ofatech.helixcore.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** The same layers as ControlCore; ControlCore's own domain and api count as part of ours. */
@AnalyzeClasses(packages = "net.ofatech.helixcore", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String ROOT = "net.ofatech.helixcore";
    private static final String CC_DOMAIN = "net.ofatech.controlcore.domain..";
    private static final String CC_API = "net.ofatech.controlcore.api..";

    @ArchTest
    static final ArchRule domainUsesOnlyTheJdkAndControlCoresDomain = classes()
            .that()
            .resideInAPackage(ROOT + ".domain..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("java..", ROOT + ".domain..", CC_DOMAIN);

    @ArchTest
    static final ArchRule apiUsesOnlyTheDomain = classes()
            .that()
            .resideInAPackage(ROOT + ".api..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("java..", ROOT + ".api..", ROOT + ".domain..", CC_DOMAIN, CC_API)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule onlyThePlatformLayerTouchesHytale = noClasses()
            .that()
            .resideOutsideOfPackage(ROOT + ".infrastructure.platforms.hytale..")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".Main")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("com.hypixel..");

    // ScienceCore is optional: a class that names its types elsewhere would stop HelixCore loading without it.
    @ArchTest
    static final ArchRule nothingRunsAsTheConsole = noClasses()
            .should()
            .dependOnClassesThat()
            .haveSimpleName("ConsoleSender")
            .because("a player's pick must never run a command with the console's permissions");

    @ArchTest
    static final ArchRule onlyItsLinkNamesScienceCore = noClasses()
            .that()
            .resideOutsideOfPackage(ROOT + ".infrastructure.platforms.sciencecore..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("net.ofatech.sciencecore..");
}
