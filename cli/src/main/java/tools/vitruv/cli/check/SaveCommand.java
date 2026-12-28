package tools.vitruv.cli.check;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import tools.vitruv.cli.configuration.SavedConfiguration;
import tools.vitruv.cli.configuration.SavedConfigurationFile;
import tools.vitruv.cli.options.ConfigurationOptions;

/**
 * The {@code save} subcommand: saves a configuration to a file. The configuration may be tentative,
 * so its problems are reported, but do not prevent it from being saved.
 */
public class SaveCommand extends ConfigurationCommand {
  /** Name of the subcommand on the command line. */
  public static final String NAME = "save";

  /**
   * Creates the command.
   *
   * @param out the stream the results are printed to
   * @param err the stream errors are printed to
   */
  public SaveCommand(PrintStream out, PrintStream err) {
    super(out, err);
  }

  @Override
  protected void addOptions(Options options) {
    options.addOption(ConfigurationOptions.load());
  }

  @Override
  protected int run(CommandLine line) throws ParseException, IOException {
    if (line.getArgs().length != 1) {
      throw new ParseException("Expected exactly one file to save the configuration to");
    }
    Path file = Path.of(line.getArgs()[0]);
    SavedConfiguration configuration =
        ConfigurationOptions.configuration(
            line, line.getOptionValue(ConfigurationOptions.LOAD_OPT));
    SavedConfigurationFile.write(file, configuration);
    out.println("Saved " + file);

    List<Finding> findings = ConfigurationCheck.check(configuration);
    new Report(out).print(findings);
    if (!findings.isEmpty()) {
      out.println();
      out.println(Report.count(findings));
    }
    return SUCCEEDED;
  }

  @Override
  protected String syntax() {
    return NAME + " <file> [-l <file>] [options]";
  }

  @Override
  protected String description() {
    return "Saves a configuration, which may be incomplete, and reports its visible problems.";
  }
}
