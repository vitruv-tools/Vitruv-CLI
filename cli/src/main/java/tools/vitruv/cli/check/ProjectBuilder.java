package tools.vitruv.cli.check;

import java.io.IOException;
import java.util.function.Consumer;
import org.apache.commons.cli.ParseException;
import tools.vitruv.cli.exceptions.MissingModelException;

/** Generates the project for a configuration and builds it. */
@FunctionalInterface
public interface ProjectBuilder {

  /**
   * Generates the project and builds it with Maven.
   *
   * @param args the command line arguments of the configuration
   * @param output receives every line Maven prints
   * @return the exit code of Maven
   * @throws ParseException if the arguments are invalid
   * @throws IOException if the files cannot be written or Maven cannot be started
   * @throws InterruptedException if the thread is interrupted while Maven runs
   * @throws MissingModelException if no package name can be derived from the metamodels
   */
  int build(String[] args, Consumer<String> output)
      throws ParseException, IOException, InterruptedException, MissingModelException;
}
