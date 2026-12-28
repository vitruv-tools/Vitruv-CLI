package tools.vitruv.cli.check;

import java.io.PrintStream;
import java.util.List;

/** Prints the findings of the checks. */
final class Report {
  private final PrintStream out;

  /**
   * Creates a report.
   *
   * @param out the stream the findings are printed to
   */
  Report(PrintStream out) {
    this.out = out;
  }

  /**
   * Prints the findings, the errors first.
   *
   * @param findings the findings
   */
  void print(List<Finding> findings) {
    findings.stream().filter(Finding::isError).forEach(this::print);
    findings.stream().filter(finding -> !finding.isError()).forEach(this::print);
  }

  /**
   * Describes how many errors and warnings there are.
   *
   * @param findings the findings
   * @return the description, e.g. {@code 1 error, 2 warnings}
   */
  static String count(List<Finding> findings) {
    long errors = findings.stream().filter(Finding::isError).count();
    return number(errors, "error") + ", " + number(findings.size() - errors, "warning");
  }

  private void print(Finding finding) {
    StringBuilder text = new StringBuilder("[").append(finding.severity()).append("] ");
    if (finding.file() != null) {
      text.append(Finding.display(finding.file()));
      if (finding.line() > 0) {
        text.append(':').append(finding.line());
      }
      text.append(": ");
    }
    text.append(finding.message().replace("\n", "\n    "));
    out.println(text);
  }

  private static String number(long count, String noun) {
    return count + " " + noun + (count == 1 ? "" : "s");
  }
}
