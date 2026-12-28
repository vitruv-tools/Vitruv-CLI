package tools.vitruv.cli.check;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.vitruv.cli.configuration.SavedConfiguration;
import tools.vitruv.cli.configuration.SavedConfigurationFile;
import tools.vitruv.cli.exceptions.MissingModelException;

class ConfigurationCommandTest {
  private static final String METAMODELS =
      "src/test/resources/model/model.ecore,src/test/resources/model/model.genmodel;"
          + "src/test/resources/model/model2.ecore,src/test/resources/model/model2.genmodel";
  private static final String REACTIONS =
      "src/test/resources/consistency/templateReactions.reactions";
  private static final String[] VALID = {"-m", METAMODELS, "-r", REACTIONS, "-u", "default"};

  @TempDir Path directory;
  private Path file;
  private final ByteArrayOutputStream out = new ByteArrayOutputStream();
  private final ByteArrayOutputStream err = new ByteArrayOutputStream();

  private final List<String> mavenOutput = new ArrayList<>();
  private int mavenExitCode;
  private Exception failure;
  private List<String> buildArguments;

  @BeforeEach
  void setUp() {
    file = directory.resolve("shop.vsum.json");
  }

  private int build(String[] args, java.util.function.Consumer<String> output)
      throws IOException, MissingModelException, InterruptedException {
    buildArguments = List.of(args);
    Files.createDirectories(projectFolder().resolve("model/target"));
    if (failure instanceof IOException exception) {
      throw exception;
    }
    if (failure instanceof MissingModelException exception) {
      throw exception;
    }
    if (failure instanceof InterruptedException exception) {
      throw exception;
    }
    if (failure instanceof IllegalStateException exception) {
      throw exception;
    }
    mavenOutput.forEach(output);
    return mavenExitCode;
  }

  private Path projectFolder() {
    return Path.of(buildArguments.get(buildArguments.indexOf("-f") + 1));
  }

  private int check(String... args) {
    return new CheckCommand(print(out), print(err), this::build).run(args);
  }

  private int save(String... args) {
    return new SaveCommand(print(out), print(err)).run(args);
  }

  private static PrintStream print(ByteArrayOutputStream stream) {
    return new PrintStream(stream, true, StandardCharsets.UTF_8);
  }

  private String output() {
    return out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
  }

  private String errors() {
    return err.toString(StandardCharsets.UTF_8);
  }

  private static String[] concat(String[] first, String... second) {
    String[] result = Arrays.copyOf(first, first.length + second.length);
    System.arraycopy(second, 0, result, first.length, second.length);
    return result;
  }

  @Test
  void savesTentativeConfigurationAndReportsWhatIsMissing() throws IOException {
    int exitCode = save(file.toString(), "-m", "missing.ecore", "-u", "default");

    assertThat(exitCode).isEqualTo(SaveCommand.SUCCEEDED);
    assertThat(output())
        .startsWith("Saved " + file + "\n")
        .contains("[ERROR] missing.ecore: The file does not exist\n")
        .contains("[ERROR] missing.ecore: The metamodel has no genmodel\n")
        .endsWith("\n2 errors, 1 warning\n");
    SavedConfiguration saved = SavedConfigurationFile.read(file);
    assertThat(saved.metamodels())
        .containsExactly(
            new SavedConfiguration.Metamodel(Path.of("missing.ecore").toAbsolutePath(), null));
  }

  @Test
  void savedConfigurationCanBeExtended() throws IOException {
    save(file.toString(), "-m", METAMODELS);
    Path extended = directory.resolve("extended.json");

    assertThat(save(extended.toString(), "-l", file.toString(), "-r", REACTIONS))
        .isEqualTo(SaveCommand.SUCCEEDED);

    SavedConfiguration configuration = SavedConfigurationFile.read(extended);
    assertThat(configuration.metamodels()).hasSize(2);
    assertThat(configuration.reactions()).containsExactly(Path.of(REACTIONS).toAbsolutePath());
  }

  @Test
  void saveNeedsExactlyOneFile() {
    assertThat(save("-m", METAMODELS)).isEqualTo(SaveCommand.FAILED);
    assertThat(save("a.json", "b.json")).isEqualTo(SaveCommand.FAILED);
    assertThat(errors()).contains("Expected exactly one file to save the configuration to");
  }

  @Test
  void saveDoesNotOverwriteAMetamodel() throws IOException {
    Path metamodel = directory.resolve("a.ecore");
    Files.writeString(metamodel, "<ecore/>");

    assertThat(save(metamodel.toString(), "-m", METAMODELS)).isEqualTo(SaveCommand.FAILED);
    assertThat(errors()).contains("Not overwriting " + metamodel);
    assertThat(metamodel).hasContent("<ecore/>");
  }

  @Test
  void configurationWithErrorsIsNotBuilt() {
    int exitCode = check("-m", METAMODELS, "-r", "missing.reactions", "-u", "default");

    assertThat(exitCode).isEqualTo(CheckCommand.NOT_BUILDABLE);
    assertThat(output())
        .startsWith("[ERROR] missing.reactions: The file does not exist\n[WARNING] ")
        .endsWith("\n1 error, 1 warning. The configuration cannot be built.\n");
    assertThat(buildArguments).isNull();
  }

  @Test
  void quickCheckDoesNotBuild() {
    assertThat(check(concat(VALID, "--quick"))).isEqualTo(CheckCommand.SUCCEEDED);
    assertThat(output())
        .endsWith("0 errors, 1 warning. Without -q, the project is also built to find all"
            + " problems.\n");
    assertThat(buildArguments).isNull();
  }

  @Test
  void savedConfigurationIsBuiltInATemporaryFolder() {
    Path folder = directory.resolve("out");
    save(concat(VALID, file.toString(), "-f", folder.toString()));
    out.reset();

    assertThat(check(file.toString())).isEqualTo(CheckCommand.SUCCEEDED);

    assertThat(output()).endsWith("The configuration can be built.\n");
    assertThat(buildArguments)
        .contains("-r", Path.of(REACTIONS).toAbsolutePath().toString())
        .doesNotContain(folder.toString());
    assertThat(folder).doesNotExist();
    assertThat(projectFolder()).doesNotExist();
  }

  @Test
  void problemsInReactionsAreReportedForTheOriginalFile() throws IOException {
    mavenExitCode = 1;
    mavenOutput.addAll(
        List.of(
            "[INFO] Validating: 'templateReactions.reactions'",
            "[WARNING] WARNING:The value is not used (file:/tmp/x/consistency/src/main/reactions/"
                + "templateReactions.reactions line : 21 column : 3)",
            "[ERROR] ERROR:missing ')' at '}' (file:/tmp/x/consistency/src/main/reactions/"
                + "templateReactions.reactions line : 12 column : 1)",
            "[ERROR] ERROR:generated is wrong (file:/tmp/x/other.reactions line : 1 column : 1)",
            "[ERROR] Failed to execute goal org.eclipse.xtext:xtext-maven-plugin -> [Help 1]"));

    assertThat(check(VALID)).isEqualTo(CheckCommand.NOT_BUILDABLE);

    String reactions = Path.of(REACTIONS).toString();
    assertThat(output())
        .contains(
            "[ERROR] " + reactions + ":12: missing ')' at '}'\n"
                + "[ERROR] generated is wrong (file:/tmp/x/other.reactions)\n"
                + "[WARNING] " + reactions + ":21: The value is not used\n")
        .doesNotContain("Failed to execute goal")
        .endsWith(
            "The configuration cannot be built. The project and the output of Maven (maven.log)"
                + " are in " + projectFolder() + "\n");
    assertThat(projectFolder().resolve(BuildCheck.LOG_FILE)).content().contains("[Help 1]");
    deleteProject();
  }

  @Test
  void otherBuildErrorsAreReportedWithoutTheHintsOfMaven() throws IOException {
    mavenExitCode = 1;
    mavenOutput.addAll(
        List.of(
            "[ERROR] /x/Foo.java:[3,4] cannot find symbol",
            "[ERROR]   symbol: class Bar",
            "[ERROR] /x/Foo.java:[3,4] cannot find symbol",
            "[ERROR] Failed to execute goal compile: Compilation failure -> [Help 1]",
            "[ERROR] ",
            "[ERROR] To see the full stack trace of the errors, re-run Maven with the -e switch.",
            "[ERROR] [Help 1] http://cwiki.apache.org"));

    assertThat(check(VALID)).isEqualTo(CheckCommand.NOT_BUILDABLE);

    assertThat(output())
        .contains(
            """
            [ERROR] /x/Foo.java:[3,4] cannot find symbol
                symbol: class Bar
                Failed to execute goal compile: Compilation failure

            """)
        .doesNotContain("cwiki", "full stack trace");
    deleteProject();
  }

  @Test
  void lastLinesAreReportedIfMavenDoesNotStart() throws IOException {
    mavenExitCode = 1;
    mavenOutput.addAll(List.of("", "'mvn' is not recognized as a command", ""));

    assertThat(check(VALID)).isEqualTo(CheckCommand.NOT_BUILDABLE);

    assertThat(output()).contains("[ERROR] 'mvn' is not recognized as a command\n");
    deleteProject();
  }

  private void deleteProject() throws IOException {
    try (var files = Files.walk(projectFolder())) {
      for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
        Files.delete(path);
      }
    }
  }

  @Test
  void failureToRunTheBuildIsNoResult() {
    failure = new IOException("Cannot run program");
    assertThat(check(VALID)).isEqualTo(CheckCommand.FAILED);
    assertThat(projectFolder()).doesNotExist();

    failure = new MissingModelException("no package");
    assertThat(check(VALID)).isEqualTo(CheckCommand.FAILED);

    failure = new InterruptedException();
    assertThat(check(VALID)).isEqualTo(CheckCommand.FAILED);
    assertThat(Thread.interrupted()).isTrue();

    failure = new IllegalStateException("unexpected");
    assertThat(check(VALID)).isEqualTo(CheckCommand.FAILED);

    assertThat(errors())
        .contains(
            "java.lang.IllegalStateException: unexpected",
            "Cannot run program",
            "The project could not be generated: no package",
            "The build was interrupted");
    assertThat(output()).doesNotContain("can be built", "cannot be built");
  }

  @ParameterizedTest
  @ValueSource(strings = {"a.json b.json", "-x", "-r a -rs b", "missing.json"})
  void invalidArgumentsFail(String args) {
    assertThat(check(args.split(" "))).isEqualTo(CheckCommand.FAILED);
    assertThat(errors()).isNotEmpty();
    assertThat(buildArguments).isNull();
  }

  @Test
  void helpDescribesTheOptions() {
    assertThat(check("-h")).isEqualTo(CheckCommand.SUCCEEDED);
    assertThat(save("--help")).isEqualTo(SaveCommand.SUCCEEDED);

    assertThat(output())
        .contains("vitruv-cli check [<file>] [-q] [options]", "--quick")
        .contains("vitruv-cli save <file> [-l <file>] [options]", "--load <file>")
        .contains("--metamodel <arg>", "--reactions <arg>");
  }
}
