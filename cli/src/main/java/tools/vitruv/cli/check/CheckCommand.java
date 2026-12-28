package tools.vitruv.cli.check;

import java.io.IOException;
import java.io.PrintStream;
import java.util.List;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import tools.vitruv.cli.configuration.SavedConfiguration;
import tools.vitruv.cli.exceptions.MissingModelException;
import tools.vitruv.cli.options.ConfigurationOptions;

/**
 * The {@code check} subcommand: reports whether the metamodels and reactions of a configuration can
 * be built, and otherwise what prevents it. The configured files and folder are not changed.
 */
public class CheckCommand extends ConfigurationCommand {
  /** Name of the subcommand on the command line. */
  public static final String NAME = "check";

  /** Exit code if the configuration cannot be built. */
  public static final int NOT_BUILDABLE = 1;

  private static final String QUICK_OPT = "q";

  private final BuildCheck buildCheck;

  /**
   * Creates the command.
   *
   * @param out the stream the results are printed to
   * @param err the stream errors are printed to
   * @param builder generates and builds the project
   */
  public CheckCommand(PrintStream out, PrintStream err, ProjectBuilder builder) {
    super(out, err);
    this.buildCheck = new BuildCheck(builder);
  }

  @Override
  protected void addOptions(Options options) {
    options.addOption(
        Option.builder(QUICK_OPT)
            .longOpt("quick")
            .desc("Only reports the problems that are visible without building the project")
            .build());
  }

  @Override
  protected int run(CommandLine line) throws ParseException, IOException {
    if (line.getArgs().length > 1) {
      throw new ParseException("Expected at most one saved configuration");
    }
    SavedConfiguration configuration =
        ConfigurationOptions.configuration(
            line, line.getArgs().length == 0 ? null : line.getArgs()[0]);

    List<Finding> findings = ConfigurationCheck.check(configuration);
    Report report = new Report(out);
    report.print(findings);
    if (findings.stream().anyMatch(Finding::isError)) {
      out.println();
      out.println(Report.count(findings) + ". The configuration cannot be built.");
      return NOT_BUILDABLE;
    }
    if (line.hasOption(QUICK_OPT)) {
      out.println();
      out.println(
          Report.count(findings) + ". Without -q, the project is also built to find all problems.");
      return SUCCEEDED;
    }
    return build(configuration, report);
  }

  private int build(SavedConfiguration configuration, Report report)
      throws ParseException, IOException {
    out.println("Building the project, this can take some minutes...");
    BuildCheck.Result result;
    try {
      result = buildCheck.build(configuration);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("The build was interrupted", e);
    } catch (MissingModelException e) {
      throw new IOException("The project could not be generated: " + e.getMessage(), e);
    }
    report.print(result.findings());
    out.println();
    if (result.successful()) {
      out.println("The configuration can be built.");
      return SUCCEEDED;
    }
    out.println(
        "The configuration cannot be built. The project and the output of Maven ("
            + BuildCheck.LOG_FILE
            + ") are in "
            + result.folder());
    return NOT_BUILDABLE;
  }

  @Override
  protected String syntax() {
    return NAME + " [<file>] [-q] [options]";
  }

  @Override
  protected String description() {
    return "Checks whether a configuration can be built. The configuration is read from the file,"
        + " the options, or both; options replace the parts in the file. Exit code: 0 no errors,"
        + " 1 cannot be built, 2 failed.";
  }
}
