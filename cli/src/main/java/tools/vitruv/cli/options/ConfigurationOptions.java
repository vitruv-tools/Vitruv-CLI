package tools.vitruv.cli.options;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import tools.vitruv.cli.configuration.SavedConfiguration;
import tools.vitruv.cli.configuration.SavedConfigurationFile;

/** The options that make up the configuration of a V-SUM project, without requiring any of them. */
public final class ConfigurationOptions {
  /** Option for the saved configuration that the other options are applied on top of. */
  public static final String LOAD_OPT = "l";

  private ConfigurationOptions() {}

  /**
   * Creates the options for the inputs of a project. None of them is required, since a saved
   * configuration may lack any of them.
   *
   * @return the options
   */
  public static Options inputs() {
    Options options = new Options();
    for (Option option :
        List.of(
            new MetamodelOption(),
            new FolderOption(),
            new UserInteractorOption(),
            new ReactionOption(),
            new ReactionsOption(),
            new ConstraintOption(),
            new ConstraintsOption())) {
      option.setRequired(false);
      options.addOption(option);
    }
    return options;
  }

  /**
   * Creates the option for loading a saved configuration.
   *
   * @return the option
   */
  public static Option load() {
    return Option.builder(LOAD_OPT)
        .longOpt("load")
        .hasArg()
        .argName("file")
        .desc(
            "Loads a saved configuration. Options on the command line replace those of the saved"
                + " configuration.")
        .build();
  }

  /**
   * Replaces the option for loading a saved configuration by the options for its content.
   *
   * @param args the command line arguments of a build
   * @return the arguments without the option, or the given arguments if they do not contain it
   * @throws ParseException if the arguments cannot be parsed
   * @throws IOException if the saved configuration cannot be read
   * @throws IllegalArgumentException if the saved configuration is invalid
   */
  public static String[] expandLoad(String[] args) throws ParseException, IOException {
    List<Option> flags = List.of(new GenmodelPrecheckOption(), new ApplyOption());
    Options options = inputs();
    options.addOption(load());
    flags.forEach(options::addOption);
    CommandLine line = new DefaultParser().parse(options, args);
    if (!line.hasOption(LOAD_OPT)) {
      return args;
    }
    List<String> expanded =
        new ArrayList<>(configuration(line, line.getOptionValue(LOAD_OPT)).toArguments());
    for (Option flag : flags) {
      if (line.hasOption(flag.getOpt())) {
        expanded.add("-" + flag.getOpt());
      }
    }
    return expanded.toArray(String[]::new);
  }

  /**
   * Returns the configuration that is given by a saved configuration and the options.
   *
   * @param line the parsed command line
   * @param savedConfiguration the file with the saved configuration, or {@code null} for none
   * @return the saved configuration, with the parts that are given as options replaced
   * @throws ParseException if mutually exclusive options are provided
   * @throws IOException if the saved configuration cannot be read
   * @throws IllegalArgumentException if the saved configuration is invalid
   */
  public static SavedConfiguration configuration(CommandLine line, String savedConfiguration)
      throws ParseException, IOException {
    requireExclusive(line);
    SavedConfiguration saved =
        savedConfiguration == null
            ? SavedConfiguration.EMPTY
            : SavedConfigurationFile.read(Path.of(savedConfiguration));
    return saved.overriddenBy(SavedConfiguration.of(line));
  }

  /**
   * Validates the mutually exclusive reaction and constraint options.
   *
   * @param line the parsed command line
   * @throws ParseException if both reaction or both constraint options are provided
   */
  public static void requireExclusive(CommandLine line) throws ParseException {
    if (line.hasOption("r") && line.hasOption("rs")) {
      throw new ParseException(
          "Options -r/--reaction and -rs/--reactions-source are mutually exclusive.");
    }
    if (line.hasOption("c") && line.hasOption("cs")) {
      throw new ParseException(
          "Options -c/--constraint and -cs/--constraints are mutually exclusive.");
    }
  }

  /**
   * Lists the reactions files in a directory.
   *
   * @param directory the directory
   * @return the {@code .reactions} files in the directory, sorted by name
   * @throws IllegalArgumentException if the directory does not exist or has no reactions files
   */
  public static List<Path> reactionFilesIn(Path directory) {
    return ReactionsOption.reactionFilesIn(directory);
  }

  /**
   * Checks that constraint files can be built into a V-SUM.
   *
   * @param files the constraint files
   * @throws IllegalArgumentException if a file does not exist, is no {@code .ocl} file or is empty
   */
  public static void checkConstraintFiles(List<Path> files) {
    ConstraintFiles.locate(files);
  }

  /**
   * Lists the constraint files in a directory.
   *
   * @param directory the directory
   * @return the {@code .ocl} files in the directory, sorted by name
   * @throws IllegalArgumentException if the directory does not exist or has no constraint files
   */
  public static List<Path> constraintFilesIn(Path directory) {
    return ConstraintFiles.list(directory);
  }
}
