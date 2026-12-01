package org.obolibrary.robot;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;

/** Tests for reasoning options at the command line. */
@RunWith(Parameterized.class)
public class ReasonCommandTest {
  /** Temporary ontologies for each command invocation. */
  @Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

  /**
   * Defines the expected subclass axioms for each command-line case.
   *
   * @return command-line options and whether indirect and redundant asserted axioms are kept
   */
  @Parameterized.Parameters(name = "{0}")
  public static Object[][] options() {
    return new Object[][] {
      {"default", new String[] {}, false, false},
      {"direct only", new String[] {"--include-indirect", "false"}, false, false},
      {"include indirect", new String[] {"--include-indirect", "true"}, true, true},
      {"short indirect option", new String[] {"-d", "YES"}, true, true},
      {
        "explicitly remove redundant axioms",
        new String[] {"--include-indirect", "true", "--remove-redundant-subclass-axioms", "true"},
        false,
        false
      },
      {
        "explicitly keep redundant axioms",
        new String[] {"--include-indirect", "true", "--remove-redundant-subclass-axioms", "false"},
        true,
        true
      },
      {"keep redundant axioms only", new String[] {"-s", "false"}, false, true},
      {
        "short removal option takes precedence",
        new String[] {"-d", "true", "-s", "true"},
        false,
        false
      }
    };
  }

  private final String[] options;
  private final boolean expectIndirect;
  private final boolean expectRedundant;

  /**
   * Set up a command-line case.
   *
   * @param name test name used by JUnit
   * @param options additional options for reason
   * @param expectIndirect whether the inferred A subclass of C axiom should be kept
   * @param expectRedundant whether the asserted D subclass of C axiom should be kept
   */
  public ReasonCommandTest(
      String name, String[] options, boolean expectIndirect, boolean expectRedundant) {
    this.options = options;
    this.expectIndirect = expectIndirect;
    this.expectRedundant = expectRedundant;
  }

  /**
   * Check the subclass axioms written by reason for a simple hierarchy.
   *
   * @throws Exception on any problem
   */
  @Test
  public void testSubclassAxioms() throws Exception {
    String ns = "http://example.org/chain#";
    File input = temporaryFolder.newFile("chain.ttl");
    File output = new File(temporaryFolder.getRoot(), "reasoned.owl");
    Files.write(
        input.toPath(),
        Arrays.asList(
            "@prefix : <" + ns + "> .",
            "@prefix owl: <http://www.w3.org/2002/07/owl#> .",
            "@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .",
            ":A a owl:Class ; rdfs:subClassOf :B .",
            ":B a owl:Class ; rdfs:subClassOf :C .",
            ":C a owl:Class .",
            ":D a owl:Class ; rdfs:subClassOf :A, :C ."),
        StandardCharsets.UTF_8);

    List<String> args =
        new ArrayList<>(
            Arrays.asList("reason", "--input", input.getPath(), "--output", output.getPath()));
    args.addAll(Arrays.asList(options));
    CommandLineInterface.execute(args.toArray(new String[0]));

    OWLOntology ontology = new IOHelper().loadOntology(output);
    OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
    assertEquals(
        "Inferred A subclass of C",
        expectIndirect,
        ontology.containsAxiom(
            df.getOWLSubClassOfAxiom(
                df.getOWLClass(IRI.create(ns + "A")), df.getOWLClass(IRI.create(ns + "C")))));
    assertEquals(
        "Asserted D subclass of C",
        expectRedundant,
        ontology.containsAxiom(
            df.getOWLSubClassOfAxiom(
                df.getOWLClass(IRI.create(ns + "D")), df.getOWLClass(IRI.create(ns + "C")))));
  }
}
