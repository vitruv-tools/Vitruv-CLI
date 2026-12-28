package tools.vitruv.cli.configuration;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apache.commons.cli.CommandLine;

/**
 * The inputs of a V-SUM project as they are given on the command line. The configuration may be
 * tentative: every part may still be missing, and the files it names do not have to exist. All
 * paths are absolute.
 *
 * @param folder the folder the project is generated in, or {@code null}
 * @param userInteractor the value of the user interactor option, or {@code null}
 * @param metamodels the metamodels with their genmodels
 * @param reactions the reactions files
 * @param reactionsDirectory the directory whose reactions files are used, or {@code null}
 * @param constraints the OCL constraint files
 * @param constraintsDirectory the directory whose constraint files are used, or {@code null}
 */
public record SavedConfiguration(
    Path folder,
    String userInteractor,
    List<Metamodel> metamodels,
    List<Path> reactions,
    Path reactionsDirectory,
    List<Path> constraints,
    Path constraintsDirectory) {

  /** A configuration without any inputs. */
  public static final SavedConfiguration EMPTY =
      new SavedConfiguration(null, null, List.of(), List.of(), null, List.of(), null);

  private static final String METAMODEL_SEPARATOR = ";";
  private static final String GENMODEL_SEPARATOR = ",";

  /**
   * A metamodel of the configuration.
   *
   * @param ecore the metamodel
   * @param genmodel the genmodel of the metamodel, or {@code null} if there is none yet
   */
  public record Metamodel(Path ecore, Path genmodel) {}

  /** Creates the configuration with unmodifiable copies of the lists. */
  public SavedConfiguration {
    metamodels = List.copyOf(metamodels);
    reactions = List.copyOf(reactions);
    constraints = List.copyOf(constraints);
  }

  /**
   * Reads the inputs from the options on the command line.
   *
   * @param line the parsed command line
   * @return the inputs that are given, with relative paths resolved against the working directory
   * @throws IllegalArgumentException if the metamodel option is malformed
   */
  public static SavedConfiguration of(CommandLine line) {
    return new SavedConfiguration(
        path(line.getOptionValue("f")),
        line.getOptionValue("u"),
        metamodels(line.getOptionValue("m")),
        paths(line.getOptionValues("r")),
        path(line.getOptionValue("rs")),
        paths(line.getOptionValues("c")),
        path(line.getOptionValue("cs")));
  }

  /**
   * Replaces the parts of this configuration that the other one also has. Reactions files and a
   * reactions directory replace each other, and so do constraint files and a constraints directory.
   *
   * @param other the configuration that takes precedence
   * @return the combined configuration
   */
  public SavedConfiguration overriddenBy(SavedConfiguration other) {
    boolean otherReactions = !other.reactions.isEmpty() || other.reactionsDirectory != null;
    boolean otherConstraints = !other.constraints.isEmpty() || other.constraintsDirectory != null;
    return new SavedConfiguration(
        other.folder != null ? other.folder : folder,
        other.userInteractor != null ? other.userInteractor : userInteractor,
        other.metamodels.isEmpty() ? metamodels : other.metamodels,
        otherReactions ? other.reactions : reactions,
        otherReactions ? other.reactionsDirectory : reactionsDirectory,
        otherConstraints ? other.constraints : constraints,
        otherConstraints ? other.constraintsDirectory : constraintsDirectory);
  }

  /**
   * Returns the command line arguments for building the configuration. Parts that are missing are
   * left out.
   *
   * @return the arguments
   * @throws IllegalArgumentException if a metamodel cannot be passed on the command line, because
   *     it has no genmodel or a path contains one of the separators
   */
  public List<String> toArguments() {
    List<String> arguments = new ArrayList<>();
    if (!metamodels.isEmpty()) {
      List<String> pairs = metamodels.stream().map(SavedConfiguration::toArgument).toList();
      arguments.addAll(List.of("-m", String.join(METAMODEL_SEPARATOR, pairs)));
    }
    addOption(arguments, "-f", folder);
    addOption(arguments, "-u", userInteractor);
    reactions.forEach(file -> addOption(arguments, "-r", file));
    addOption(arguments, "-rs", reactionsDirectory);
    constraints.forEach(file -> addOption(arguments, "-c", file));
    addOption(arguments, "-cs", constraintsDirectory);
    return arguments;
  }

  private static void addOption(List<String> arguments, String option, Object value) {
    if (value != null) {
      arguments.add(option);
      arguments.add(value.toString());
    }
  }

  private static String toArgument(Metamodel metamodel) {
    if (metamodel.genmodel() == null) {
      throw new IllegalArgumentException("Metamodel has no genmodel: " + metamodel.ecore());
    }
    for (Path file : List.of(metamodel.ecore(), metamodel.genmodel())) {
      if (file.toString().contains(METAMODEL_SEPARATOR)
          || file.toString().contains(GENMODEL_SEPARATOR)) {
        throw new IllegalArgumentException(
            "The path of a metamodel or genmodel must not contain ',' or ';': " + file);
      }
    }
    return metamodel.ecore() + GENMODEL_SEPARATOR + metamodel.genmodel();
  }

  private static List<Metamodel> metamodels(String value) {
    if (value == null) {
      return List.of();
    }
    List<Metamodel> metamodels = new ArrayList<>();
    for (String pair : value.split(METAMODEL_SEPARATOR)) {
      if (pair.isBlank()) {
        continue;
      }
      String[] files = pair.split(GENMODEL_SEPARATOR);
      if (files.length > 2 || files.length == 0 || files[0].isBlank()) {
        throw new IllegalArgumentException(
            "Expected <metamodel>.ecore,<genmodel>.genmodel but got: " + pair.trim());
      }
      metamodels.add(new Metamodel(path(files[0]), files.length == 2 ? path(files[1]) : null));
    }
    return metamodels;
  }

  private static List<Path> paths(String[] values) {
    return values == null
        ? List.of()
        : Arrays.stream(values).map(SavedConfiguration::path).toList();
  }

  private static Path path(String value) {
    return value == null ? null : Path.of(value.trim()).toAbsolutePath().normalize();
  }
}
