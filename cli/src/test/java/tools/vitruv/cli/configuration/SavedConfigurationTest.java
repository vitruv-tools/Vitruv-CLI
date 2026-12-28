package tools.vitruv.cli.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.ParseException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.vitruv.cli.configuration.SavedConfiguration.Metamodel;
import tools.vitruv.cli.options.ConfigurationOptions;

class SavedConfigurationTest {
  private static SavedConfiguration parse(String... args) throws ParseException {
    return SavedConfiguration.of(new DefaultParser().parse(ConfigurationOptions.inputs(), args));
  }

  private static Path absolute(String path) {
    return Path.of(path).toAbsolutePath().normalize();
  }

  @Test
  void readsAllOptions() throws ParseException {
    SavedConfiguration configuration =
        parse(
            "-m", "a.ecore,a.genmodel; b.ecore ;", "-f", "out", "-u", "default", "-r",
            "1.reactions", "--reaction", "x/../2.reactions", "-c", "c.ocl");

    assertThat(configuration)
        .isEqualTo(
            new SavedConfiguration(
                absolute("out"),
                "default",
                List.of(
                    new Metamodel(absolute("a.ecore"), absolute("a.genmodel")),
                    new Metamodel(absolute("b.ecore"), null)),
                List.of(absolute("1.reactions"), absolute("2.reactions")),
                null,
                List.of(absolute("c.ocl")),
                null));
  }

  @Test
  void argumentsLeadToTheSameConfiguration() throws ParseException {
    SavedConfiguration files =
        parse(
            "-m", "a.ecore,a.genmodel;b.ecore,b.genmodel", "-f", "out", "-u", "default", "-r",
            "1.reactions", "-r", "2.reactions", "-c", "c.ocl", "-c", "d.ocl");
    SavedConfiguration directories = parse("-rs", "reactions", "-cs", "constraints");

    assertThat(parse(files.toArguments().toArray(String[]::new))).isEqualTo(files);
    assertThat(parse(directories.toArguments().toArray(String[]::new))).isEqualTo(directories);
    assertThat(SavedConfiguration.EMPTY.toArguments()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"a.ecore,a.genmodel,b.ecore", ",a.genmodel", ","})
  void malformedMetamodelsAreRejected(String value) {
    assertThatThrownBy(() -> parse("-m", value))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Expected <metamodel>.ecore,<genmodel>.genmodel but got: " + value);
  }

  @Test
  void otherConfigurationReplacesOnlyWhatItContains() throws ParseException {
    SavedConfiguration saved =
        parse("-m", "a.ecore,a.genmodel", "-f", "out", "-r", "1.reactions", "-cs", "constraints");

    assertThat(saved.overriddenBy(SavedConfiguration.EMPTY)).isEqualTo(saved);
    assertThat(SavedConfiguration.EMPTY.overriddenBy(saved)).isEqualTo(saved);
    assertThat(saved.overriddenBy(parse("-rs", "reactions", "-c", "c.ocl", "-u", "default")))
        .isEqualTo(
            parse(
                "-m", "a.ecore,a.genmodel", "-f", "out", "-rs", "reactions", "-c", "c.ocl", "-u",
                "default"));
  }

  @Test
  void metamodelWithoutGenmodelCannotBeBuilt() throws ParseException {
    SavedConfiguration configuration = parse("-m", "a.ecore");

    assertThatThrownBy(configuration::toArguments)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Metamodel has no genmodel: " + absolute("a.ecore"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"a,b.ecore", "a;b.ecore"})
  void separatorsInMetamodelPathsAreRejected(String name) {
    SavedConfiguration configuration =
        SavedConfiguration.EMPTY.overriddenBy(
            new SavedConfiguration(
                null,
                null,
                List.of(new Metamodel(absolute(name), absolute("a.genmodel"))),
                List.of(),
                null,
                List.of(),
                null));

    assertThatThrownBy(configuration::toArguments)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("must not contain ',' or ';'");
  }
}
