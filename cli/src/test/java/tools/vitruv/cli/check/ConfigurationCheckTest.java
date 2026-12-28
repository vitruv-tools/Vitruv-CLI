package tools.vitruv.cli.check;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.vitruv.cli.check.Finding.Severity;
import tools.vitruv.cli.configuration.SavedConfiguration;
import tools.vitruv.cli.configuration.SavedConfiguration.Metamodel;

class ConfigurationCheckTest {
  private static final Path RESOURCES = Path.of("src/test/resources");
  private static final String DEVICE =
      "<eClassifiers xsi:type=\"ecore:EClass\" name=\"Device\" eSuperTypes=\"#//Component\"/>";

  private static final String NAMESPACE2 = "http://vitruv.tools/methodologisttemplate/model2";

  @TempDir Path directory;
  private Path ecore;
  private Path genmodel;
  private Path ecore2;
  private Path genmodel2;
  private Path reactions;
  private List<Metamodel> metamodels;

  @BeforeEach
  void copyConfiguration() throws IOException {
    ecore = copy("model/model.ecore");
    genmodel = copy("model/model.genmodel");
    ecore2 = copy("model/model2.ecore");
    genmodel2 = copy("model/model2.genmodel");
    replace(genmodel2, "modelPluginID=", "creationIcons=\"false\" modelPluginID=");
    reactions = copy("consistency/templateReactions.reactions");
    metamodels = List.of(new Metamodel(ecore, genmodel), new Metamodel(ecore2, genmodel2));
  }

  private Path copy(String resource) throws IOException {
    Path source = RESOURCES.resolve(resource);
    return Files.copy(source, directory.resolve(source.getFileName()));
  }

  private static void replace(Path file, String text, String replacement) throws IOException {
    String content = Files.readString(file);
    assertThat(content).contains(text);
    Files.writeString(file, content.replace(text, replacement));
  }

  private static SavedConfiguration configuration(List<Metamodel> metamodels, Path... reactions) {
    return new SavedConfiguration(
        null, "default", metamodels, List.of(reactions), null, List.of(), null);
  }

  private List<Finding> check() {
    return ConfigurationCheck.check(configuration(metamodels, reactions));
  }

  private static List<String> errors(List<Finding> findings) {
    return findings.stream().filter(Finding::isError).map(Finding::message).toList();
  }

  @Test
  void validConfigurationHasNoFindings() {
    assertThat(check()).isEmpty();
  }

  @Test
  void checkDoesNotChangeTheFiles() throws IOException {
    replace(genmodel, "creationIcons=\"false\"", "");
    String before = Files.readString(genmodel);

    assertThat(check())
        .containsExactly(
            new Finding(
                Severity.WARNING,
                genmodel,
                0,
                "Would set creationIcons=false. (applied by --precheck-genmodel --apply)"));
    assertThat(genmodel).hasContent(before);
  }

  @Test
  void emptyConfigurationLacksEverything() {
    List<Finding> findings = ConfigurationCheck.check(SavedConfiguration.EMPTY);

    assertThat(errors(findings))
        .containsExactly(
            "No metamodels are configured (-m)", "No user interactor is configured (-u default)");
    assertThat(findings)
        .contains(
            new Finding(
                Severity.WARNING,
                null,
                0,
                "No reactions are configured (-r or -rs), so changes are not propagated"));
  }

  @Test
  void missingFilesAreReported() throws IOException {
    Files.delete(ecore);
    Files.delete(genmodel2);
    Files.delete(reactions);

    // the import of the missing metamodel is no additional problem
    assertThat(check())
        .containsExactly(
            new Finding(Severity.ERROR, ecore, 0, "The file does not exist"),
            new Finding(Severity.ERROR, genmodel2, 0, "The file does not exist"),
            new Finding(Severity.ERROR, reactions, 0, "The file does not exist"));
  }

  @Test
  void missingGenmodelIsReported() {
    metamodels = List.of(new Metamodel(ecore, genmodel), new Metamodel(ecore2, null));

    assertThat(check())
        .containsExactly(new Finding(Severity.ERROR, ecore2, 0, "The metamodel has no genmodel"));
  }

  @Test
  void malformedXmlIsReportedWithItsLine() throws IOException {
    replace(ecore2, "</ecore:EPackage>", "");

    assertThat(check())
        .singleElement()
        .satisfies(
            finding -> {
              assertThat(finding.file()).isEqualTo(ecore2);
              assertThat(finding.line()).isEqualTo(Files.readAllLines(ecore2).size() + 1);
              assertThat(finding.message()).contains("must start and end within the same entity");
            });
  }

  @Test
  void missingTypeIsReportedWithItsLine() throws IOException {
    replace(ecore, "upperBound=\"-1\" eType=\"#//Component\"/>", "eType=\"#//Komponent\"/>");

    assertThat(check())
        .containsExactly(
            new Finding(Severity.ERROR, ecore, 11, "Unresolved reference '//Komponent'."));
  }

  @Test
  void invalidMetamodelIsReported() throws IOException {
    replace(ecore2, "</ecore:EPackage>", "<eClassifiers xsi:type=\"ecore:EClass\" name=\"Root\"/>"
        + "</ecore:EPackage>");

    assertThat(errors(check()))
        .containsExactly("model2: There may not be two classifiers named 'Root'");
  }

  @Test
  void filesOfTheWrongTypeAreReported() throws IOException {
    metamodels = List.of(new Metamodel(genmodel, ecore));

    assertThat(errors(ConfigurationCheck.check(configuration(metamodels))))
        .containsExactly("Contains no Ecore package", "Contains no genmodel");
  }

  @Test
  void referencesAreResolvedInTheFolderOfTheProject() throws IOException {
    Path other = Files.createDirectory(directory.resolve("other"));
    metamodels =
        List.of(
            new Metamodel(ecore, genmodel),
            new Metamodel(
                Files.move(ecore2, other.resolve("model2.ecore")),
                Files.move(genmodel2, other.resolve("model2.genmodel"))));
    replace(ecore, DEVICE, DEVICE.replace("//Component", "//Component model2.ecore#//Link"));

    assertThat(check()).isEmpty();

    replace(ecore, "model2.ecore#//Link", "other/model2.ecore#//Link");

    assertThat(errors(check()))
        .containsExactly(
            "Refers to 'other/model2.ecore' (//Link), but the project contains all metamodels in"
                + " one folder, so it has to refer to 'model2.ecore'");
  }

  @Test
  void referencesToUnknownElementsAndFilesAreReported() throws IOException {
    replace(
        ecore,
        DEVICE,
        DEVICE.replace("//Component", "//Component model2.ecore#//None unknown.ecore#//Some"));

    assertThat(errors(check()))
        .containsExactly(
            "Refers to elements that do not exist in 'model2.ecore': //None",
            "Refers to 'unknown.ecore' (//Some), which is not part of the configuration");
  }

  /** The generated packages are registered globally if a V-SUM was used in the same process. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void referenceByNamespaceIsReportedWithTheFileName(boolean registered) throws IOException {
    replace(ecore, DEVICE, DEVICE.replace("//Component", "//Component " + NAMESPACE2 + "#//Link"));
    Object previous = EPackage.Registry.INSTANCE.remove(NAMESPACE2);
    try {
      if (registered) {
        EPackage.Registry.INSTANCE.put(NAMESPACE2, packageWithLink());
      }

      assertThat(errors(check()))
          .containsExactly(
              "Refers to '"
                  + NAMESPACE2
                  + "' (//Link), but metamodels are only found by their file name, so it has to"
                  + " refer to 'model2.ecore'");
    } finally {
      EPackage.Registry.INSTANCE.remove(NAMESPACE2);
      if (previous != null) {
        EPackage.Registry.INSTANCE.put(NAMESPACE2, previous);
      }
    }
  }

  private static EPackage packageWithLink() {
    EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
    ePackage.setName("model2");
    ePackage.setNsURI(NAMESPACE2);
    EClass link = EcoreFactory.eINSTANCE.createEClass();
    link.setName("Link");
    ePackage.getEClassifiers().add(link);
    new ResourceImpl(URI.createURI(NAMESPACE2)).getContents().add(ePackage);
    return ePackage;
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://www.eclipse.org/emf/2002/Ecore#//EString",
        "http://www.eclipse.org/emf/2003/XMLType#//String"
      })
  void typesOfTheBasePackagesAreFound(String type) throws IOException {
    replace(
        ecore2,
        "</ecore:EPackage>",
        "<eClassifiers xsi:type=\"ecore:EClass\" name=\"Extra\"><eStructuralFeatures"
            + " xsi:type=\"ecore:EAttribute\" name=\"x\" eType=\"ecore:EDataType "
            + type
            + "\"/></eClassifiers></ecore:EPackage>");

    assertThat(errors(check())).isEmpty();
  }

  @Test
  void messagesContainTheNamesOfTheElements() throws IOException {
    replace(
        ecore2,
        "</ecore:EPackage>",
        "<eClassifiers xsi:type=\"ecore:EClass\" name=\"Extra\"><eStructuralFeatures"
            + " xsi:type=\"ecore:EAttribute\" name=\"x\"/></eClassifiers></ecore:EPackage>");

    assertThat(errors(check()))
        .containsExactly(
            "Extra.x: The required feature 'eAttributeType' of 'Extra.x' must be set",
            "Extra.x: The typed element must have a type");
  }

  @Test
  void outdatedGenmodelIsOnlyAWarning() throws IOException {
    replace(genmodel, "model.ecore#//Device", "model.ecore#//Gone");

    assertThat(check())
        .containsExactly(
            new Finding(
                Severity.WARNING,
                genmodel,
                0,
                "Refers to elements that do not exist in 'model.ecore': //Gone"),
            new Finding(
                Severity.WARNING,
                genmodel,
                0,
                "Has no entries for Device, so their code is missing"));
  }

  @Test
  void genmodelOfAnotherMetamodelIsReported() {
    metamodels = List.of(new Metamodel(ecore, genmodel2), new Metamodel(ecore2, genmodel));

    assertThat(check())
        .extracting(Finding::message)
        .containsExactly(
            "Does not generate code for the package 'model'",
            "Does not generate code for the package 'model2'");
  }

  @Test
  void unusableGenmodelIsReported() throws IOException {
    replace(genmodel2, "modelPluginID=\"tools.vitruv.methodologisttemplate.model\"", "");

    assertThat(errors(check())).containsExactly("The modelPluginID is missing");
  }

  @Test
  void metamodelsMustDifferInNameAndNamespace() throws IOException {
    Path other = Files.createDirectory(directory.resolve("other"));
    Path sameName = Files.copy(ecore2, other.resolve("MODEL.ecore"));
    metamodels = List.of(new Metamodel(ecore, genmodel), new Metamodel(sameName, genmodel2));

    assertThat(errors(check()))
        .contains(
            "Has the same file name as "
                + ecore
                + ", but the project contains all metamodels in one folder");

    metamodels = List.of(new Metamodel(ecore, genmodel), new Metamodel(ecore2, genmodel2));
    replace(ecore2, "methodologisttemplate/model2", "methodologisttemplate/model");

    assertThat(errors(check()))
        .contains(
            "Uses the namespace URI 'http://vitruv.tools/methodologisttemplate/model', which "
                + ecore
                + " uses as well");
  }

  @Test
  void separatorsInPathsAreReported() throws IOException {
    Path renamed = Files.move(genmodel, directory.resolve("a,b.genmodel"));
    metamodels = List.of(new Metamodel(ecore, renamed), new Metamodel(ecore2, genmodel2));

    assertThat(errors(check()))
        .containsExactly(
            "The path of a metamodel or genmodel must not contain ',' or ';': " + renamed);
  }

  @Test
  void importsOfReactionsAreChecked() throws IOException {
    replace(reactions, "methodologisttemplate/model2\"", "methodologisttemplate/model3\"");
    replace(reactions, "execute actions in model2", "execute actions in model2 import other");

    assertThat(check())
        .containsExactly(
            new Finding(
                Severity.ERROR,
                reactions,
                3,
                "Imports 'http://vitruv.tools/methodologisttemplate/model3', but no configured"
                    + " metamodel has this namespace URI"),
            new Finding(
                Severity.ERROR,
                reactions,
                7,
                "Imports the reactions 'other', which no configured reactions file declares"));
  }

  @Test
  void namesOfReactionsMustBeUnique() throws IOException {
    Path copy = Files.copy(reactions, directory.resolve("copy.reactions"));
    Path other = Files.createDirectory(directory.resolve("other"));
    Path sameName = Files.writeString(other.resolve("copy.reactions"), "// nothing");

    List<Finding> findings =
        ConfigurationCheck.check(configuration(metamodels, reactions, copy, sameName));

    assertThat(findings)
        .contains(
            new Finding(
                Severity.ERROR,
                copy,
                5,
                "The name 'model2Model2' is already used by the reactions in " + reactions));
    assertThat(errors(findings))
        .anyMatch(message -> message.startsWith("Has the same file name as " + copy))
        .anyMatch(message -> message.startsWith("Declares no reactions"))
        .hasSize(3);
  }

  @Test
  void directoriesAndConstraintsAreChecked() {
    Path missing = directory.resolve("missing");
    SavedConfiguration configuration =
        new SavedConfiguration(
            null, "custom", metamodels, List.of(), missing, List.of(), missing);
    List<String> errors = new ArrayList<>(errors(ConfigurationCheck.check(configuration)));

    assertThat(errors)
        .containsExactly(
            "Reactions directory does not exist: " + missing,
            "Constraints directory does not exist: " + missing,
            "The user interactor 'custom' is not supported, only 'default' is");
  }
}
