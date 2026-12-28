package tools.vitruv.cli.check;

import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.HelpFormatter;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import tools.vitruv.cli.options.ConfigurationOptions;

/** A subcommand that works on a configuration without building the project in its folder. */
abstract class ConfigurationCommand {
  /** Exit code if the command succeeded. */
  public static final int SUCCEEDED = 0;

  /** Exit code if the arguments are invalid or the command could not be executed. */
  public static final int FAILED = 2;

  /** The stream the results are printed to. */
  protected final PrintStream out;
  private final PrintStream err;

  /**
   * Creates the command.
   *
   * @param out the stream the results are printed to
   * @param err the stream errors are printed to
   */
  protected ConfigurationCommand(PrintStream out, PrintStream err) {
    this.out = out;
    this.err = err;
  }

  /**
   * Runs the command.
   *
   * @param args the arguments after the subcommand name
   * @return the exit code
   */
  public final int run(String[] args) {
    Options options = ConfigurationOptions.inputs();
    addOptions(options);
    options.addOption(Option.builder("h").longOpt("help").desc("Prints this help").build());
    try {
      CommandLine line = new DefaultParser().parse(options, args);
      if (line.hasOption("h")) {
        printUsage(options);
        return SUCCEEDED;
      }
      return run(line);
    } catch (ParseException e) {
      err.println("Invalid arguments: " + e.getMessage());
      printUsage(options);
      return FAILED;
    } catch (IllegalArgumentException | IOException e) {
      err.println(e.getMessage());
      return FAILED;
    } catch (RuntimeException e) {
      // the exit code of an uncaught exception would be mistaken for a result
      e.printStackTrace(err);
      return FAILED;
    }
  }

  /**
   * Adds the options of the command to those of the configuration.
   *
   * @param options the options
   */
  protected abstract void addOptions(Options options);

  /**
   * Runs the command.
   *
   * @param line the parsed arguments
   * @return the exit code
   * @throws ParseException if the arguments are invalid
   * @throws IOException if a file cannot be read or written
   */
  protected abstract int run(CommandLine line) throws ParseException, IOException;

  /**
   * Returns the syntax of the command.
   *
   * @return the syntax for the help
   */
  protected abstract String syntax();

  /**
   * Returns what the command does.
   *
   * @return the description for the help
   */
  protected abstract String description();

  private void printUsage(Options options) {
    new HelpFormatter()
        .printHelp(
            new PrintWriter(out, true),
            HelpFormatter.DEFAULT_WIDTH,
            "vitruv-cli " + syntax(),
            description(),
            options,
            HelpFormatter.DEFAULT_LEFT_PAD,
            HelpFormatter.DEFAULT_DESC_PAD,
            "");
  }
}
