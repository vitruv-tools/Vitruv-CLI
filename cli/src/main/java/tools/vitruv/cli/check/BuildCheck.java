package tools.vitruv.cli.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.cli.ParseException;
import tools.vitruv.cli.configuration.SavedConfiguration;
import tools.vitruv.cli.exceptions.MissingModelException;

/** Tries whether a configuration can be built, in a temporary folder. */
final class BuildCheck {
  /** Name of the file with the output of Maven in the folder of a failed build. */
  static final String LOG_FILE = "maven.log";

  private static final int MAXIMUM_LINES = 20;

  /** An issue that the Reactions language reports for a file. */
  private static final Pattern LANGUAGE_ISSUE =
      Pattern.compile(
          "\\[(?:ERROR|WARNING)] (ERROR|WARNING):(.*) \\((.*) line : (\\d+) column : \\d+\\)");

  private static final Pattern ERROR_LINE = Pattern.compile("\\[ERROR]\\s*(.*)");

  private final ProjectBuilder builder;

  /**
   * The result of a build.
   *
   * @param successful whether the project was built
   * @param findings the problems reported by the build
   * @param folder the folder of the project if the build failed, otherwise {@code null}
   */
  record Result(boolean successful, List<Finding> findings, Path folder) {}

  /**
   * Creates the check.
   *
   * @param builder generates and builds the project
   */
  BuildCheck(ProjectBuilder builder) {
    this.builder = builder;
  }

  /**
   * Builds the configuration in a temporary folder. The folder is kept if the build fails.
   *
   * @param configuration a configuration without errors
   * @return the result of the build
   * @throws ParseException if the configuration is incomplete
   * @throws IOException if the files cannot be written or Maven cannot be started
   * @throws InterruptedException if the thread is interrupted while Maven runs
   * @throws MissingModelException if no package name can be derived from the metamodels
   */
  Result build(SavedConfiguration configuration)
      throws ParseException, IOException, InterruptedException, MissingModelException {
    Path folder = Files.createTempDirectory("vitruv-check-").toRealPath();
    SavedConfiguration temporary =
        configuration.overriddenBy(
            new SavedConfiguration(folder, null, List.of(), List.of(), null, List.of(), null));
    List<String> output = new ArrayList<>();
    int exitCode;
    try {
      exitCode = builder.build(temporary.toArguments().toArray(String[]::new), output::add);
    } catch (ParseException
        | IOException
        | InterruptedException
        | MissingModelException
        | RuntimeException e) {
      delete(folder);
      throw e;
    }
    List<Finding> findings =
        languageIssues(output, ConfigurationCheck.reactionsFiles(configuration));
    if (exitCode == 0) {
      delete(folder);
      return new Result(true, findings, null);
    }
    if (findings.stream().noneMatch(Finding::isError)) {
      findings.add(Finding.error(null, failure(output)));
    }
    Files.write(folder.resolve(LOG_FILE), output);
    return new Result(false, findings, folder);
  }

  private static List<Finding> languageIssues(List<String> output, List<Path> reactionsFiles) {
    Set<Finding> findings = new LinkedHashSet<>();
    for (String line : output) {
      Matcher matcher = LANGUAGE_ISSUE.matcher(line.strip());
      if (matcher.matches()) {
        String location = matcher.group(3);
        // the project contains a copy, but the problem has to be fixed in the original
        Path source =
            reactionsFiles.stream()
                .filter(file -> location.endsWith("/" + encodedName(file)))
                .findFirst()
                .orElse(null);
        String message =
            source == null ? matcher.group(2) + " (" + location + ")" : matcher.group(2);
        int lineNumber = source == null ? 0 : Integer.parseInt(matcher.group(4));
        findings.add(
            "ERROR".equals(matcher.group(1))
                ? Finding.error(source, lineNumber, message)
                : Finding.warning(source, lineNumber, message));
      }
    }
    return new ArrayList<>(findings);
  }

  /** Returns the name of the file as it is written in a URI. */
  private static String encodedName(Path file) {
    return file.toUri().getRawPath().replaceFirst(".*/", "");
  }

  /** Returns the errors Maven reports, without the general hints that follow them. */
  private static String failure(List<String> output) {
    Set<String> errors = new LinkedHashSet<>();
    for (String line : output) {
      Matcher matcher = ERROR_LINE.matcher(line.strip());
      if (!matcher.matches()) {
        continue;
      }
      String error = matcher.group(1).replaceFirst("\\s*(-> )?\\[Help 1]$", "");
      if (error.startsWith("To see the full stack trace")) {
        break;
      }
      if (!error.isBlank()) {
        errors.add(error);
      }
    }
    List<String> lines = new ArrayList<>(errors);
    if (lines.isEmpty()) {
      List<String> printed = output.stream().filter(line -> !line.isBlank()).toList();
      lines.addAll(printed.subList(Math.max(0, printed.size() - MAXIMUM_LINES), printed.size()));
    }
    String message = String.join("\n", lines.subList(0, Math.min(MAXIMUM_LINES, lines.size())));
    return message.isEmpty() ? "Maven failed without a message" : message;
  }

  private static void delete(Path folder) throws IOException {
    try (Stream<Path> files = Files.walk(folder)) {
      for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(file);
      }
    }
  }
}
