package com.venuelookup.architecture;

import jakarta.persistence.Entity;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
		packages = "com.venuelookup",
		importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

	@ArchTest
	static final ArchRule controllersDoNotDependOnRepositories =
			noClasses()
					.that().resideInAPackage("com.venuelookup..controller..")
					.should().dependOnClassesThat().resideInAPackage("com.venuelookup..repository..");

	@ArchTest
	static final ArchRule controllersDoNotDependOnJpaEntities =
			noClasses()
					.that().resideInAPackage("com.venuelookup..controller..")
					.should().dependOnClassesThat().areAnnotatedWith(Entity.class);

	@ArchTest
	static final ArchRule usersFeatureDoesNotAccessVenueRepositories =
			noClasses()
					.that().resideInAPackage("com.venuelookup.users..")
					.should().dependOnClassesThat().resideInAPackage("com.venuelookup.venues.repository..");

	@ArchTest
	static final ArchRule venuesFeatureDoesNotAccessUserRepositories =
			noClasses()
					.that().resideInAPackage("com.venuelookup.venues..")
					.should().dependOnClassesThat().resideInAPackage("com.venuelookup.users.repository..");

	@ArchTest
	static final ArchRule bookingsFeatureDoesNotAccessVenueRepositories =
			noClasses()
					.that().resideInAPackage("com.venuelookup.bookings..")
					.should().dependOnClassesThat().resideInAPackage("com.venuelookup.venues.repository..");
}
