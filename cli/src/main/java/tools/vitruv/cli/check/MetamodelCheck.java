package tools.vitruv.cli.check;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.eclipse.emf.codegen.ecore.genmodel.GenModel;
import org.eclipse.emf.codegen.ecore.genmodel.GenModelPackage;
import org.eclipse.emf.codegen.ecore.genmodel.GenPackage;
import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.ENamedElement;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.Diagnostician;
import org.eclipse.emf.ecore.util.EObjectValidator;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.XMIException;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.emf.ecore.xml.type.XMLTypePackage;
import org.xml.sax.SAXParseException;
import tools.vitruv.cli.configuration.SavedConfiguration.Metamodel;
import tools.vitruv.cli.options.GenmodelPrecheck;

/**
 * Checks whether the metamodels and genmodels of a configuration can be loaded and fit together.
 *
 * <p>The generated project contains all metamodels and genmodels in a single folder. References
 * between them are therefore resolved as if the files were in one folder, wherever they are now.
 */
final class MetamodelCheck {
  /** The folder of the generated project the metamodels are copied to. */
  private static final URI MODEL_FOLDER = URI.createURI("vitruv-project:/model/");

  private static final int MAXIMUM_ELEMENTS = 5;

  private static final String XMI_LOCATION = " \\([^()]*, -?\\d+, -?\\d+\\)$";

  private final List<Finding> findings = new ArrayList<>();
  private final Map<URI, Path> sources = new HashMap<>();
  private final Map<String, Path> namespaces = new LinkedHashMap<>();
  private final ResourceSet resourceSet = new ResourceSetImpl();
  private boolean complete = true;

  /**
   * Checks the metamodels.
   *
   * @param metamodels the metamodels of the configuration
   */
  MetamodelCheck(List<Metamodel> metamodels) {
    resourceSet.setPackageRegistry(basePackages());
    resourceSet
        .getResourceFactoryRegistry()
        .getExtensionToFactoryMap()
        .put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
    checkFileNames(metamodels);
    for (Metamodel metamodel : metamodels) {
      addSource(metamodel.ecore());
      addSource(metamodel.genmodel());
    }
    // all namespaces have to be known before the references are checked
    List<EPackage> packages =
        metamodels.stream().map(metamodel -> readEcore(metamodel.ecore())).toList();
    for (int i = 0; i < packages.size(); i++) {
      check(metamodels.get(i), packages.get(i));
    }
  }

  /**
   * Returns the problems of the metamodels and genmodels.
   *
   * @return the findings in the order of the metamodels
   */
  List<Finding> findings() {
    return List.copyOf(findings);
  }

  /**
   * Returns the namespace URIs of all packages of the metamodels.
   *
   * @return the namespace URIs
   */
  Set<String> namespaceUris() {
    return namespaces.keySet();
  }

  /**
   * Returns whether all metamodels could be read, such that {@link #namespaceUris()} is complete.
   *
   * @return {@code false} if a metamodel is missing or unreadable
   */
  boolean allMetamodelsRead() {
    return complete;
  }

  private void checkFileNames(List<Metamodel> metamodels) {
    Map<String, Path> fileNames = new TreeMap<>();
    for (Metamodel metamodel : metamodels) {
      for (Path file : new Path[] {metamodel.ecore(), metamodel.genmodel()}) {
        if (file == null) {
          continue;
        }
        Path other = fileNames.putIfAbsent(fileName(file).toLowerCase(Locale.ROOT), file);
        if (other != null) {
          findings.add(
              Finding.error(
                  file,
                  other.equals(file)
                      ? "The file is used for more than one metamodel"
                      : "Has the same file name as "
                          + Finding.display(other)
                          + ", but the project contains all metamodels in one folder"));
        }
      }
    }
  }

  private void addSource(Path file) {
    if (file != null) {
      URI projectUri = projectUri(file);
      sources.put(projectUri, file);
      resourceSet
          .getURIConverter()
          .getURIMap()
          .put(projectUri, URI.createFileURI(file.toString()));
    }
  }

  private void check(Metamodel metamodel, EPackage ePackage) {
    if (ePackage != null) {
      checkReferences(metamodel.ecore(), ePackage.eResource(), true);
      validate(metamodel.ecore(), ePackage);
    }
    if (metamodel.genmodel() == null) {
      findings.add(Finding.error(metamodel.ecore(), "The metamodel has no genmodel"));
      return;
    }
    checkGenmodel(metamodel.genmodel(), ePackage);
  }

  /** Returns the root package of the metamodel, or {@code null} if it cannot be read. */
  private EPackage readEcore(Path file) {
    Resource resource = load(file);
    if (resource == null) {
      complete = false;
      return null;
    }
    if (resource.getContents().isEmpty()
        || !(resource.getContents().get(0) instanceof EPackage ePackage)) {
      complete = false;
      findings.add(Finding.error(file, "Contains no Ecore package"));
      return null;
    }
    addNamespaces(file, ePackage);
    return ePackage;
  }

  private void addNamespaces(Path file, EPackage ePackage) {
    String uri = ePackage.getNsURI();
    if (uri != null && !uri.isBlank()) {
      Path other = namespaces.putIfAbsent(uri, file);
      if (other != null && !other.equals(file)) {
        findings.add(
            Finding.error(
                file,
                "Uses the namespace URI '"
                    + uri
                    + "', which "
                    + Finding.display(other)
                    + " uses as well"));
      }
    }
    ePackage.getESubpackages().forEach(subpackage -> addNamespaces(file, subpackage));
  }

  private void validate(Path file, EPackage ePackage) {
    for (Diagnostic diagnostic : new NamingDiagnostician().validate(ePackage).getChildren()) {
      boolean unresolvedReference =
          EObjectValidator.DIAGNOSTIC_SOURCE.equals(diagnostic.getSource())
              && diagnostic.getCode() == EObjectValidator.EOBJECT__EVERY_PROXY_RESOLVES;
      if (unresolvedReference || diagnostic.getSeverity() < Diagnostic.WARNING) {
        continue;
      }
      String message = describe(diagnostic) + diagnostic.getMessage();
      findings.add(
          diagnostic.getSeverity() >= Diagnostic.ERROR
              ? Finding.error(file, message)
              : Finding.warning(file, message));
    }
  }

  private void checkGenmodel(Path file, EPackage ePackage) {
    Resource resource = load(file);
    if (resource == null) {
      return;
    }
    if (resource.getContents().isEmpty()
        || !(resource.getContents().get(0) instanceof GenModel genModel)) {
      findings.add(Finding.error(file, "Contains no genmodel"));
      return;
    }
    boolean usable = true;
    if (genModel.getModelPluginID() == null || genModel.getModelPluginID().isBlank()) {
      findings.add(Finding.error(file, "The modelPluginID is missing"));
      usable = false;
    }
    if (genModel.getGenPackages().isEmpty()) {
      findings.add(Finding.error(file, "Contains no package to generate code for"));
      usable = false;
    }
    checkReferences(file, resource, false);
    if (!usable) {
      return;
    }
    if (ePackage != null) {
      checkGeneratedPackages(file, genModel, ePackage);
    }
    try {
      for (GenmodelPrecheck.Issue issue : new GenmodelPrecheck().inspect(file.toFile())) {
        findings.add(
            Finding.warning(file, issue.message + " (applied by --precheck-genmodel --apply)"));
      }
    } catch (IllegalArgumentException e) {
      findings.add(Finding.error(file, e.getMessage()));
    }
  }

  private void checkGeneratedPackages(Path file, GenModel genModel, EPackage ePackage) {
    Set<EClassifier> generated = new HashSet<>();
    boolean containsPackage = false;
    for (GenPackage genPackage : genModel.getAllGenPackagesWithClassifiers()) {
      containsPackage |= genPackage.getEcorePackage() == ePackage;
      genPackage
          .getGenClassifiers()
          .forEach(genClassifier -> generated.add(genClassifier.getEcoreClassifier()));
    }
    containsPackage |=
        genModel.getGenPackages().stream()
            .anyMatch(genPackage -> genPackage.getEcorePackage() == ePackage);
    if (!containsPackage) {
      findings.add(
          Finding.warning(
              file, "Does not generate code for the package '" + ePackage.getName() + "'"));
      return;
    }
    List<String> missing = new ArrayList<>();
    ePackage
        .eAllContents()
        .forEachRemaining(
            element -> {
              if (element instanceof EClassifier classifier && !generated.contains(classifier)) {
                missing.add(qualifiedName(classifier));
              }
            });
    if (!missing.isEmpty()) {
      findings.add(
          Finding.warning(
              file,
              "Has no entries for " + String.join(", ", missing) + ", so their code is missing"));
    }
  }

  /** Loads a file of the project and returns {@code null} if it is missing or unreadable. */
  private Resource load(Path file) {
    if (!Files.isRegularFile(file)) {
      findings.add(Finding.error(file, "The file does not exist"));
      return null;
    }
    URI uri = projectUri(file);
    Resource resource;
    try {
      resource = resourceSet.getResource(uri, true);
    } catch (RuntimeException e) {
      // the details are in the errors of the resource
      resource = resourceSet.getResource(uri, false);
      if (resource == null || resource.getErrors().isEmpty()) {
        findings.add(Finding.error(file, "The file cannot be read: " + e.getMessage()));
        return null;
      }
    }
    for (Resource.Diagnostic error : resource.getErrors()) {
      findings.add(Finding.error(file, line(error), message(error)));
    }
    return resource.getErrors().isEmpty() ? resource : null;
  }

  private void checkReferences(Path file, Resource resource, boolean required) {
    // sorted, since the order in which the references are found is not stable
    Map<String, Set<String>> targetsByDocument = new TreeMap<>();
    for (EObject target : EcoreUtil.UnresolvedProxyCrossReferencer.find(resource).keySet()) {
      URI uri = EcoreUtil.getURI(target);
      if (!isUnreadableSource(uri.trimFragment())) {
        targetsByDocument
            .computeIfAbsent(uri.trimFragment().toString(), document -> new TreeSet<>())
            .add(String.valueOf(uri.fragment()));
      }
    }
    targetsByDocument.forEach(
        (document, targets) -> {
          String message = describeReferences(URI.createURI(document), targets);
          // code is generated without the genmodel entries that refer to missing elements
          findings.add(required ? Finding.error(file, message) : Finding.warning(file, message));
        });
  }

  /**
   * Returns the packages every metamodel can refer to. The global registry may contain more of
   * them, e.g. the generated packages of the metamodels, which the build does not know.
   */
  private static EPackage.Registry basePackages() {
    EPackage.Registry registry = new EPackageRegistryImpl();
    for (EPackage basePackage :
        List.of(EcorePackage.eINSTANCE, XMLTypePackage.eINSTANCE, GenModelPackage.eINSTANCE)) {
      registry.put(basePackage.getNsURI(), basePackage);
    }
    return registry;
  }

  /** Returns whether the document is a file of the configuration that is reported anyway. */
  private boolean isUnreadableSource(URI document) {
    Resource resource = resourceSet.getResource(document, false);
    return sources.containsKey(document)
        && resource != null
        && (resource.getContents().isEmpty() || !resource.getErrors().isEmpty());
  }

  private String describeReferences(URI document, Set<String> targets) {
    String name = document.deresolve(MODEL_FOLDER).toString();
    String elements = targets.stream().limit(MAXIMUM_ELEMENTS).collect(Collectors.joining(", "));
    if (targets.size() > MAXIMUM_ELEMENTS) {
      elements += " and " + (targets.size() - MAXIMUM_ELEMENTS) + " more";
    }
    if (sources.containsKey(document)) {
      return "Refers to elements that do not exist in '" + name + "': " + elements;
    }
    String reference = "Refers to '" + name + "' (" + elements + "), ";
    if (namespaces.containsKey(document.toString())) {
      return reference
          + "but metamodels are only found by their file name, so it has to refer to '"
          + fileName(namespaces.get(document.toString()))
          + "'";
    }
    if (document.segmentCount() > 0
        && sources.containsKey(inModelFolder(document.lastSegment()))) {
      return reference
          + "but the project contains all metamodels in one folder, so it has to refer to '"
          + document.lastSegment()
          + "'";
    }
    return reference + "which is not part of the configuration";
  }

  private static String describe(Diagnostic diagnostic) {
    return !diagnostic.getData().isEmpty()
            && diagnostic.getData().get(0) instanceof ENamedElement element
            && element.getName() != null
        ? qualifiedName(element) + ": "
        : "";
  }

  private static String qualifiedName(ENamedElement element) {
    return element.eContainer() instanceof ENamedElement container
            && container.eContainer() != null
        ? qualifiedName(container) + "." + element.getName()
        : String.valueOf(element.getName());
  }

  private static int line(Resource.Diagnostic diagnostic) {
    if (diagnostic instanceof XMIException exception
        && exception.getCause() instanceof SAXParseException cause) {
      return Math.max(cause.getLineNumber(), 0);
    }
    return Math.max(diagnostic.getLine(), 0);
  }

  private static String message(Resource.Diagnostic diagnostic) {
    if (diagnostic instanceof XMIException exception
        && exception.getCause() instanceof SAXParseException cause) {
      return cause.getMessage();
    }
    return String.valueOf(diagnostic.getMessage()).replaceFirst(XMI_LOCATION, "");
  }

  private static URI projectUri(Path file) {
    return inModelFolder(URI.encodeSegment(fileName(file), false));
  }

  private static URI inModelFolder(String encodedName) {
    // the folder ends with an empty segment
    return MODEL_FOLDER.trimSegments(1).appendSegment(encodedName);
  }

  private static String fileName(Path file) {
    return file.getFileName().toString();
  }

  /** Uses the names of the elements in the messages, instead of their internal representation. */
  private static final class NamingDiagnostician extends Diagnostician {
    @Override
    public String getObjectLabel(EObject object) {
      return object instanceof ENamedElement element && element.getName() != null
          ? qualifiedName(element)
          : super.getObjectLabel(object);
    }
  }
}
