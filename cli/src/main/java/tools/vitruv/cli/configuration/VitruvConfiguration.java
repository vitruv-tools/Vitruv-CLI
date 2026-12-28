package tools.vitruv.cli.configuration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.emf.codegen.ecore.genmodel.GenModel;
import org.eclipse.emf.codegen.ecore.genmodel.GenModelPackage;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;

/** The VitruvConfiguration class is used to store the configuration of the Vitruv CLI. */
@Slf4j
public class VitruvConfiguration {

  /**
   * -- SETTER -- Sets the local path of the configuration.
   *
   * <p>-- GETTER -- Returns the local path of the configuration.
   */
  @Getter @Setter private Path localPath;

  /** -- GETTER -- Returns the package name. */
  @Getter private String packageName;

  /**
   * -- SETTER -- Sets the workflow of the configuration.
   *
   * <p>-- GETTER -- Returns the workflow of the configuration.
   */
  @Getter @Setter private File workflow;

  /** -- GETTER -- Returns the model names. */
  @Getter private final List<String> modelNames = new ArrayList<>();

  private final List<MetamodelLocation> metamodelLocations = new ArrayList<>();

  /** -- GETTER -- Returns the reaction file locations used by the CLI. */
  @Getter private final List<Path> reactionLocations = new ArrayList<>();

  /** -- GETTER -- Returns the OCL constraint files of the project. */
  @Getter private final List<ConstraintLocation> constraintLocations = new ArrayList<>();

  /**
   * Adds a metamodel location to the configuration.
   *
   * @param metamodelLocation The metamodel location to add.
   */
  public void addMetamodelLocations(MetamodelLocation metamodelLocation) {
    this.metamodelLocations.add(metamodelLocation);
  }

  /**
   * Sets the metamodel locations using a semicolon-separated list of {@code ecore,genmodel} pairs.
   *
   * @param paths The metamodel argument string.
   */
  public void setMetaModelLocations(String paths) {
    // Register the GenModel resource factory
    String nsUri = "";
    Resource.Factory.Registry reg = Resource.Factory.Registry.INSTANCE;
    reg.getExtensionToFactoryMap().put("ecore", new XMIResourceFactoryImpl());
    reg.getExtensionToFactoryMap().put("genmodel", new XMIResourceFactoryImpl());

    // Register the GenModel package
    GenModelPackage.eINSTANCE.eClass();

    for (String modelPaths : paths.split(";")) {
      String metamodelPath = modelPaths.split(",")[0];
      String genmodelPath = modelPaths.split(",")[1];

      File metamodel = new File(metamodelPath);
      File genmodel = new File(genmodelPath);

      String localModelDirectory = "";

      // getting the URI from the genmodels
      ResourceSet resourceSet = new ResourceSetImpl();
      URI uri = URI.createFileURI(metamodel.getAbsolutePath().trim());
      Resource resource = resourceSet.getResource(uri, true);
      if (!resource.getContents().isEmpty()
          && resource.getContents().get(0) instanceof EPackage ePackage) {
        // Load the GenModel to get the modelPluginID
        URI genmodelURI = URI.createFileURI(genmodel.getAbsolutePath());
        nsUri = genmodelURI.toString();
        Resource genmodelResource = resourceSet.getResource(genmodelURI, true);
        modelNames.add(ePackage.getName());
        if (!genmodelResource.getContents().isEmpty()
            && genmodelResource.getContents().get(0) instanceof GenModel genModel) {
          String packageString = removeLastSegment(genModel.getModelPluginID());
          log.info("--------------------->>>>  " + packageString);
          this.setPackageName(packageString);
          localModelDirectory = genModel.getModelDirectory();
        }
      }

      this.addMetamodelLocations(
          new MetamodelLocation(metamodel, genmodel, nsUri, localModelDirectory));
    }
  }

  /**
   * Sets the reaction file locations used by the CLI.
   *
   * @param reactionLocations list of paths to reaction files.
   */
  public void setReactionLocations(List<Path> reactionLocations) {
    this.reactionLocations.clear();
    if (reactionLocations != null) {
      this.reactionLocations.addAll(reactionLocations);
    }
  }

  /**
   * Returns the fully qualified names of the change propagation specifications that are generated
   * for the configured reaction files, in the order of the reaction files.
   *
   * @return the change propagation specification class names.
   */
  public List<String> getChangePropagationSpecificationNames() {
    List<String> specificationNames = new ArrayList<>();
    for (Path reactionLocation : reactionLocations) {
      for (ReactionsFile.Declaration segment : readReactions(reactionLocation).segments()) {
        String name = segment.name();
        specificationNames.add(
            "mir.reactions."
                + name
                + "."
                + name.substring(0, 1).toUpperCase()
                + name.substring(1)
                + "ChangePropagationSpecification");
      }
    }
    return specificationNames;
  }

  private static ReactionsFile readReactions(Path file) {
    try {
      return ReactionsFile.read(file);
    } catch (IOException e) {
      throw new IllegalArgumentException("Could not read file " + file + ": " + e.getMessage(), e);
    }
  }

  /**
   * Sets the OCL constraint files of the project.
   *
   * @param constraintLocations the constraint files with distinct names
   */
  public void setConstraintLocations(List<ConstraintLocation> constraintLocations) {
    this.constraintLocations.clear();
    if (constraintLocations != null) {
      this.constraintLocations.addAll(constraintLocations);
    }
  }

  /**
   * Returns the classpath resource names of the constraint files in the generated VSUM.
   *
   * @return the resource names in the order of the constraint files
   */
  public List<String> getConstraintResources() {
    return constraintLocations.stream().map(ConstraintLocation::resourceName).toList();
  }

  /**
   * Returns the versions of the Vitruvius artifacts the generated project uses.
   *
   * @return the versions, which depend on whether the project has constraints
   */
  public ProjectVersions getProjectVersions() {
    return ProjectVersions.forProject(!constraintLocations.isEmpty());
  }

  /**
   * Removes the last segment of a string.
   *
   * @param input The input string.
   * @return The input string without the last segment.
   */
  public static String removeLastSegment(String input) {
    int lastDotIndex = input.lastIndexOf('.');
    if (lastDotIndex == -1) {
      // No dot found, return the original string
      return input;
    }
    return input.substring(0, lastDotIndex);
  }

  /**
   * Returns the metamodel locations.
   *
   * @return The metamodel locations.
   */
  public List<MetamodelLocation> getMetaModelLocations() {
    return this.metamodelLocations;
  }

  /**
   * Sets the package name.
   *
   * @param packageName The package name.
   */
  public void setPackageName(String packageName) {
    this.packageName = packageName.replace("\\s", "");
  }
}
