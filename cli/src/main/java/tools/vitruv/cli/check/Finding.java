package tools.vitruv.cli.check;

import java.nio.file.Path;

/**
 * A problem of a configuration.
 *
 * @param severity whether the problem prevents the configuration from being built
 * @param file the file with the problem, or {@code null} if it concerns the whole configuration
 * @param line the line in the file, or 0 if it is unknown
 * @param message what the problem is
 */
public record Finding(Severity severity, Path file, int line, String message) {

  /** Severity of a finding. */
  public enum Severity {
    /** The configuration cannot be built. */
    ERROR,
    /** The configuration may still be built, but probably not as intended. */
    WARNING
  }

  static Finding error(Path file, int line, String message) {
    return new Finding(Severity.ERROR, file, line, message);
  }

  static Finding error(Path file, String message) {
    return error(file, 0, message);
  }

  static Finding warning(Path file, int line, String message) {
    return new Finding(Severity.WARNING, file, line, message);
  }

  static Finding warning(Path file, String message) {
    return warning(file, 0, message);
  }

  /**
   * Returns whether the finding is an error.
   *
   * @return {@code true} if the configuration cannot be built because of it
   */
  public boolean isError() {
    return severity == Severity.ERROR;
  }

  /** Returns files in the working directory relative to it, as they are usually given. */
  static String display(Path file) {
    Path workingDirectory = Path.of("").toAbsolutePath();
    return file.startsWith(workingDirectory)
        ? workingDirectory.relativize(file).toString()
        : file.toString();
  }
}
