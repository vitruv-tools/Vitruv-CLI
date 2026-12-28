package tools.vitruv.cli.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.vitruv.cli.configuration.SavedConfiguration.Metamodel;

class SavedConfigurationFileTest {
  @TempDir Path directory;
  private Path file;

  @BeforeEach
  void setUp() {
    file = directory.resolve("configurations/shop.vsum.json");
  }

  private SavedConfiguration complete() {
    return new SavedConfiguration(
        directory.resolve("out"),
        "default",
        List.of(
            new Metamodel(directory.resolve("a.ecore"), directory.resolve("a.genmodel")),
            new Metamodel(directory.resolve("b c.ecore"), null)),
        List.of(directory.resolve("r1.reactions"), directory.resolve("sub/r2.reactions")),
        null,
        List.of(),
        directory.resolve("configurations"));
  }

  @Test
  void writesPathsRelativeToTheFile() throws IOException {
    SavedConfigurationFile.write(file, complete());

    assertThat(file)
        .hasContent(
            """
            {
              "version" : 1,
              "folder" : "../out",
              "userInteractor" : "default",
              "metamodels" : [
                {
                  "ecore" : "../a.ecore",
                  "genmodel" : "../a.genmodel"
                },
                {
                  "ecore" : "../b c.ecore"
                }
              ],
              "reactions" : [
                "../r1.reactions",
                "../sub/r2.reactions"
              ],
              "constraintsDirectory" : "."
            }
            """);
  }

  @Test
  void readsWhatWasWritten() throws IOException {
    SavedConfigurationFile.write(file, complete());

    assertThat(SavedConfigurationFile.read(file)).isEqualTo(complete());
  }

  @Test
  void emptyConfigurationCanBeSaved() throws IOException {
    SavedConfigurationFile.write(file, SavedConfiguration.EMPTY);

    assertThat(SavedConfigurationFile.read(file)).isEqualTo(SavedConfiguration.EMPTY);
  }

  @Test
  void movedFileRefersToTheFilesNextToIt() throws IOException {
    SavedConfigurationFile.write(file, complete());
    Path moved = directory.resolve("other/configurations/moved.json");
    Files.createDirectories(moved.getParent());
    Files.move(file, moved);

    assertThat(SavedConfigurationFile.read(moved).reactions())
        .containsExactly(
            directory.resolve("other/r1.reactions"), directory.resolve("other/sub/r2.reactions"));
  }

  @Test
  void replacesASavedConfiguration() throws IOException {
    SavedConfigurationFile.write(file, complete());
    SavedConfigurationFile.write(file, SavedConfiguration.EMPTY);

    assertThat(SavedConfigurationFile.read(file)).isEqualTo(SavedConfiguration.EMPTY);
  }

  @ParameterizedTest
  @CsvSource({"<ecore/>", "null", "{}", "'{\"name\": \"x\"}'"})
  void doesNotReplaceOtherFiles(String content) throws IOException {
    Path other = Files.writeString(directory.resolve("model.ecore"), content);
    SavedConfiguration configuration = complete();

    assertThatThrownBy(() -> SavedConfigurationFile.write(other, configuration))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Not overwriting " + other);
    assertThat(other).hasContent(content);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{}|the version is missing",
        "null|the version is missing",
        "{\"version\": 2}|has version 2",
        "{\"version\": 1, \"reaction\": []}|line 1: Unrecognized field \"reaction\"",
        "{\"version\": 1, \"metamodels\": [{\"genmodel\": \"a\"}]}|a metamodel has no 'ecore'",
        "{\"version\": 1,|line 1"
      })
  void invalidFilesAreRejected(String content, String reason) throws IOException {
    Path invalid = Files.writeString(directory.resolve("invalid.json"), content);

    assertThatThrownBy(() -> SavedConfigurationFile.read(invalid))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(invalid.toString())
        .hasMessageContaining(reason);
  }

  @Test
  void missingFileIsRejected() {
    assertThatThrownBy(() -> SavedConfigurationFile.read(file))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not exist");
  }
}
