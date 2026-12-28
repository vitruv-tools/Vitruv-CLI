package tools.vitruv.cli.check;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import tools.vitruv.cli.configuration.SavedConfiguration;
import tools.vitruv.cli.options.ConfigurationOptions;
import tools.vitruv.cli.options.UserInteractorOption;

/**
 * Finds the problems of a configuration that are visible without building it. A configuration
 * without findings may still fail to build, e.g. because of a mistake inside a reaction.
 */
final class ConfigurationCheck {
  private ConfigurationCheck() {}

  /**
   * Checks a configuration without changing any of its files.
   *
   * @param configuration the configuration
   * @return the problems that were found
   */
  static List<Finding> check(SavedConfiguration configuration) {
    List<Finding> findings = new ArrayList<>();
    if (configuration.metamodels().isEmpty()) {
      findings.add(Finding.error(null, "No metamodels are configured (-m)"));
    }
    MetamodelCheck metamodels = new MetamodelCheck(configuration.metamodels());
    findings.addAll(metamodels.findings());
    checkReactions(configuration, metamodels, findings);
    checkConstraints(configuration, findings);
    checkUserInteractor(configuration.userInteractor(), findings);
    if (findings.stream().noneMatch(Finding::isError)) {
      try {
        configuration.toArguments();
      } catch (IllegalArgumentException e) {
        findings.add(Finding.error(null, e.getMessage()));
      }
    }
    return findings;
  }

  /**
   * Returns the reactions files of a configuration, including those in its reactions directory.
   *
   * @param configuration the configuration
   * @return the reactions files
   * @throws IllegalArgumentException if the reactions directory is missing or empty
   */
  static List<Path> reactionsFiles(SavedConfiguration configuration) {
    List<Path> files = new ArrayList<>(configuration.reactions());
    if (configuration.reactionsDirectory() != null) {
      files.addAll(ConfigurationOptions.reactionFilesIn(configuration.reactionsDirectory()));
    }
    return files;
  }

  private static void checkReactions(
      SavedConfiguration configuration, MetamodelCheck metamodels, List<Finding> findings) {
    try {
      List<Path> files = reactionsFiles(configuration);
      if (files.isEmpty()) {
        findings.add(
            Finding.warning(
                null, "No reactions are configured (-r or -rs), so changes are not propagated"));
      }
      findings.addAll(new ReactionsCheck(files, metamodels).findings());
    } catch (IllegalArgumentException e) {
      findings.add(Finding.error(null, e.getMessage()));
    }
  }

  private static void checkConstraints(SavedConfiguration configuration, List<Finding> findings) {
    try {
      ConfigurationOptions.checkConstraintFiles(configuration.constraints());
      if (configuration.constraintsDirectory() != null) {
        ConfigurationOptions.checkConstraintFiles(
            ConfigurationOptions.constraintFilesIn(configuration.constraintsDirectory()));
      }
    } catch (IllegalArgumentException e) {
      findings.add(Finding.error(null, e.getMessage()));
    }
  }

  private static void checkUserInteractor(String userInteractor, List<Finding> findings) {
    if (userInteractor == null) {
      findings.add(
          Finding.error(
              null,
              "No user interactor is configured (-u " + UserInteractorOption.DEFAULT + ")"));
    } else if (!UserInteractorOption.DEFAULT.equals(userInteractor)) {
      findings.add(
          Finding.error(
              null,
              "The user interactor '"
                  + userInteractor
                  + "' is not supported, only '"
                  + UserInteractorOption.DEFAULT
                  + "' is"));
    }
  }
}
