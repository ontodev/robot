package org.obolibrary.robot;

import java.util.*;
import java.util.regex.Pattern;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.Options;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Handles inputs and outputs for the {@link TemplateOperation}.
 *
 * @author <a href="mailto:james@overton.ca">James A. Overton</a>
 */
public class TemplateCommand implements Command {
  /** Logger. */
  private static final Logger logger = LoggerFactory.getLogger(TemplateCommand.class);

  /** Namespace for error messages. */
  private static final String NS = "template#";

  /** Error message when user provides --merge-before and --merge-after as true. */
  private static final String mergeError =
      NS + "MERGE ERROR merge-before and merge-after cannot be combined";

  /** Error message when a template is not provided. */
  private static final String missingTemplateError =
      NS + "MISSING TEMPLATE ERROR at least one template is required";

  /** Error message when the header file is not provided */
  private static final String missingRobotHeaderError =
      NS + "MISSING ROBOT HEADER ERROR header is required";

  private static final String mismatchedRobotHeaderError =
      NS
          + "MISMATCHED ROBOT HEADER mismatched template file header and external template file header";

  private static final Pattern conflictMarker =
      Pattern.compile("(?:<{7}|>{7}|[|]{7})(?:\\s.*)?|={7}");

  private static final String conflictMarkerError =
      NS + "CONFLICT MARKER ERROR unresolved Git conflict marker in row %d of %s";

  /** Store the command-line options for the command. */
  private Options options;

  /** Initialize the command. */
  public TemplateCommand() {
    Options o = CommandLineHelper.getCommonOptions();
    o.addOption("i", "input", true, "load ontology to merge from a file");
    o.addOption("I", "input-iri", true, "load ontology to merge from an IRI");
    o.addOption("o", "output", true, "save ontology to a file");
    o.addOption("O", "ontology-iri", true, "set the output ontology IRI");
    o.addOption("V", "version-iri", true, "set the output version IRI");
    o.addOption("t", "template", true, "read template from a file");
    o.addOption(
        null,
        "strict",
        false,
        "parse ontologies strictly and reject Git conflict markers in templates");
    o.addOption("a", "ancestors", false, "MIREOT ancestors into results");
    o.addOption("m", "merge-before", false, "merge into input ontology before any output");
    o.addOption("M", "merge-after", false, "merge into input ontology after any output");
    o.addOption(
        "c", "collapse-import-closure", true, "if true, collapse the import closure when merging");
    o.addOption(
        "A", "include-annotations", true, "if true, include ontology annotations from merge input");
    o.addOption("f", "force", true, "if true, do not exit on error");
    o.addOption("e", "errors", true, "write errors to this path (TSV or CSV)");
    o.addOption("E", "external-template", true, "external robot template data file");

    options = o;
  }

  /**
   * Name of the command.
   *
   * @return name
   */
  public String getName() {
    return "template";
  }

  /**
   * Brief description of the command.
   *
   * @return description
   */
  public String getDescription() {
    return "build an ontology from a template";
  }

  /**
   * Command-line usage for the command.
   *
   * @return usage
   */
  public String getUsage() {
    return "robot template --input <file> " + "--template <file> " + "--output <file>";
  }

  /**
   * Command-line options for the command.
   *
   * @return options
   */
  public Options getOptions() {
    return options;
  }

  /**
   * Handle the command-line and file operations for the TemplateOperation.
   *
   * @param args strings to use as arguments
   */
  public void main(String[] args) {
    try {
      execute(null, args);
    } catch (Exception e) {
      CommandLineHelper.handleException(e);
    }
  }

  /**
   * Given an input state and command line arguments, build a new ontology from the given template,
   * and return a state with the new ontology.
   *
   * @param state the state from the previous command, or null
   * @param args the command-line arguments
   * @return the state with the filtered ontology
   * @throws Exception on any problem
   */
  public CommandState execute(CommandState state, String[] args) throws Exception {
    CommandLine line = CommandLineHelper.getCommandLine(getUsage(), getOptions(), args);
    if (line == null) {
      return null;
    }

    if (state == null) {
      state = new CommandState();
    }

    IOHelper ioHelper = CommandLineHelper.getIOHelper(line);
    state = CommandLineHelper.updateInputOntology(ioHelper, state, line, false);
    OWLOntology inputOntology = state.getOntology();

    // Override default reasoner options with command-line options
    Map<String, String> templateOptions = TemplateOperation.getDefaultOptions();
    for (String option : templateOptions.keySet()) {
      if (line.hasOption(option)) {
        templateOptions.put(option, line.getOptionValue(option));
      }
    }

    // Read the whole CSV into a nested list of strings.
    List<String> templatePaths = CommandLineHelper.getOptionalValues(line, "template");
    if (templatePaths.size() == 0) {
      throw new IllegalArgumentException(missingTemplateError);
    }
    boolean strict = line.hasOption("strict");
    Map<String, List<List<String>>> tables = new LinkedHashMap<>();
    for (String templatePath : templatePaths) {
      List<List<String>> table = TemplateHelper.readTable(templatePath);
      if (strict) {
        validateConflictMarkers(templatePath, table);
      }
      tables.put(templatePath, table);
    }

    // Handle external template files.
    List<String> externalTemplatePath =
        CommandLineHelper.getOptionValues(line, "external-template");
    if (externalTemplatePath.size() > 0) {
      List<List<String>> externalTemplate = new ArrayList<>();
      externalTemplate = TemplateHelper.readTable(externalTemplatePath.get(0));
      if (strict) {
        validateConflictMarkers(externalTemplatePath.get(0), externalTemplate);
      }
      if (externalTemplate.size() == 0) {
        throw new IllegalArgumentException(missingRobotHeaderError);
      }
      // Insert externalTemplate into all the template file data appropriately
      for (String templatePath : templatePaths) {
        List<List<String>> template = tables.get(templatePath);
        // check that the first lines (headers) are the same
        if (compareHeaders(template.get(0), externalTemplate.get(0))) {
          template.add(1, externalTemplate.get(1));
        } else {
          throw new IllegalArgumentException(mismatchedRobotHeaderError);
        }
      }
    }

    // Process the templates
    OWLOntology outputOntology =
        TemplateOperation.template(inputOntology, ioHelper, tables, templateOptions);

    boolean collapseImports =
        CommandLineHelper.getBooleanValue(line, "collapse-import-closure", false);
    boolean includeAnnotations =
        CommandLineHelper.getBooleanValue(line, "include-annotations", false);

    // if the --ancestors option is used,
    // MIREOT in all the ancestors of the outputOntology terms
    // from the inputOntology, with just their labels.
    // Do not MIREOT the terms defined in the template,
    // just their dependencies!
    boolean hasAncestors = CommandLineHelper.getBooleanValue(line, "ancestors", false, true);
    if (hasAncestors && inputOntology != null) {
      Set<IRI> iris = OntologyHelper.getIRIs(outputOntology);
      iris.removeAll(TemplateHelper.getIRIs(tables, ioHelper));
      OWLOntology ancestors =
          MireotOperation.getAncestors(
              inputOntology, null, iris, MireotOperation.getDefaultAnnotationProperties());
      MergeOperation.mergeInto(ancestors, outputOntology, includeAnnotations, collapseImports);
    }

    // Either merge-then-save, save-then-merge, or don't merge
    boolean mergeBefore = CommandLineHelper.getBooleanValue(line, "merge-before", false, true);
    boolean mergeAfter = CommandLineHelper.getBooleanValue(line, "merge-after", false, true);
    if (mergeBefore && mergeAfter) {
      throw new IllegalArgumentException(mergeError);
    }
    if (mergeBefore) {
      MergeOperation.mergeInto(outputOntology, inputOntology, includeAnnotations, collapseImports);
      CommandLineHelper.maybeSaveOutput(line, inputOntology);
      state.setOntology(inputOntology);
    } else if (mergeAfter) {
      CommandLineHelper.maybeSaveOutput(line, outputOntology);
      MergeOperation.mergeInto(outputOntology, inputOntology, includeAnnotations, collapseImports);
      state.setOntology(inputOntology);
    } else {
      // Set ontology and version IRI
      String versionIRI = CommandLineHelper.getOptionalValue(line, "version-iri");
      String ontologyIRI = CommandLineHelper.getOptionalValue(line, "ontology-iri");
      if (ontologyIRI != null || versionIRI != null) {
        OntologyHelper.setOntologyIRI(outputOntology, ontologyIRI, versionIRI);
      }
      CommandLineHelper.maybeSaveOutput(line, outputOntology);
      state.setOntology(outputOntology);
    }

    return state;
  }

  /**
   * Reject Git conflict markers in the first column of a parsed template row.
   *
   * @param path name of the source template
   * @param table parsed template rows
   */
  private static void validateConflictMarkers(String path, List<List<String>> table) {
    for (int rowIndex = 0; rowIndex < table.size(); rowIndex++) {
      List<String> row = table.get(rowIndex);
      if (!row.isEmpty() && conflictMarker.matcher(row.get(0)).matches()) {
        throw new IllegalArgumentException(String.format(conflictMarkerError, rowIndex + 1, path));
      }
    }
  }

  /**
   * Compare the headers for the template file and the external template file. Return true if they
   * match, false otherwise.
   *
   * @param templateHeader header from template file
   * @param externalTemplateHeader header from external template file
   * @return true for match, false for mismatch
   */
  private boolean compareHeaders(List<String> templateHeader, List<String> externalTemplateHeader) {
    if (templateHeader.size() == externalTemplateHeader.size()) {
      int numElements = templateHeader.size();
      for (int index = 0; index < numElements; index++) {
        if (!templateHeader.get(index).equals(externalTemplateHeader.get(index))) return false;
      }
      return true;
    }
    return false;
  }
}
