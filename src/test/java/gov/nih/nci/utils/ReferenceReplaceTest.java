package gov.nih.nci.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Before;
import org.junit.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/** Merge retargets every reference to the retiring (source) class onto the surviving (target) class (M8). */
public class ReferenceReplaceTest {

    private static final String NS = "http://ncicb.nci.nih.gov/xml/owl/EVS/Thesaurus.owl#";

    private final OWLDataFactory df = OWLManager.getOWLDataFactory();
    private OWLOntologyManager man;
    private OWLOntology ont;

    private final OWLClass source = cls("C1");
    private final OWLClass target = cls("C2");
    private final OWLClass referrer = cls("C3");
    private final OWLClass other = cls("C4");
    private final OWLObjectProperty role = df.getOWLObjectProperty(IRI.create(NS + "R100"));
    private final OWLAnnotationProperty assoc = df.getOWLAnnotationProperty(IRI.create(NS + "A8"));

    @Before
    public void setUp() throws Exception {
        man = OWLManager.createOWLOntologyManager();
        ont = man.createOntology(IRI.create("http://example.org/test"));
    }

    private OWLClass cls(String code) {
        return df.getOWLClass(IRI.create(NS + code));
    }

    /** Applies the retargeting for {@code axiom} and returns the resulting axioms about the referrer. */
    private Set<OWLAxiom> retarget(OWLAxiom axiom) {
        man.addAxiom(ont, axiom);
        List<OWLOntologyChange> changes = new ReferenceReplace(df, ont).retargetRefs(source, target);
        man.applyChanges(changes);
        Set<OWLAxiom> result = new HashSet<>(ont.getAxioms());
        return result;
    }

    @Test
    public void childOfSourceBecomesChildOfTarget() {
        Set<OWLAxiom> axioms = retarget(df.getOWLSubClassOfAxiom(referrer, source));
        assertTrue(axioms.contains(df.getOWLSubClassOfAxiom(referrer, target)));
        assertFalse(axioms.contains(df.getOWLSubClassOfAxiom(referrer, source)));
    }

    @Test
    public void someValuesFromFillerIsRetargeted() {
        Set<OWLAxiom> axioms = retarget(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectSomeValuesFrom(role, source)));
        assertTrue(axioms.contains(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectSomeValuesFrom(role, target))));
    }

    // Regression: allValuesFrom used to be rebuilt as someValuesFrom.
    @Test
    public void allValuesFromStaysAllValuesFrom() {
        Set<OWLAxiom> axioms = retarget(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectAllValuesFrom(role, source)));
        assertTrue(axioms.contains(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectAllValuesFrom(role, target))));
        assertFalse(axioms.contains(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectSomeValuesFrom(role, target))));
    }

    @Test
    public void definedClassGenusAndFillerAreRetargeted() {
        Set<OWLAxiom> axioms = retarget(df.getOWLEquivalentClassesAxiom(referrer,
                df.getOWLObjectIntersectionOf(source, df.getOWLObjectSomeValuesFrom(role, source))));
        assertTrue(axioms.contains(df.getOWLEquivalentClassesAxiom(referrer,
                df.getOWLObjectIntersectionOf(target, df.getOWLObjectSomeValuesFrom(role, target)))));
    }

    // Regression: a union used to be rebuilt as an intersection.
    @Test
    public void unionStaysAUnion() {
        Set<OWLAxiom> axioms = retarget(df.getOWLSubClassOfAxiom(referrer,
                df.getOWLObjectUnionOf(df.getOWLObjectSomeValuesFrom(role, source), other)));
        assertTrue(axioms.contains(df.getOWLSubClassOfAxiom(referrer,
                df.getOWLObjectUnionOf(df.getOWLObjectSomeValuesFrom(role, target), other))));
    }

    @Test
    public void roleGroupMembersAreRetargeted() {
        Set<OWLAxiom> axioms = retarget(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectIntersectionOf(
                df.getOWLObjectSomeValuesFrom(role, source), df.getOWLObjectSomeValuesFrom(role, other))));
        assertTrue(axioms.contains(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectIntersectionOf(
                df.getOWLObjectSomeValuesFrom(role, target), df.getOWLObjectSomeValuesFrom(role, other)))));
    }

    @Test
    public void cardinalityFillersAreRetargeted() {
        Set<OWLAxiom> axioms = retarget(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectMinCardinality(1, role, source)));
        assertTrue(axioms.contains(df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectMinCardinality(1, role, target))));
    }

    @Test
    public void associationValueIsRetargeted() {
        Set<OWLAxiom> axioms = retarget(df.getOWLAnnotationAssertionAxiom(assoc, referrer.getIRI(), source.getIRI()));
        assertTrue(axioms.contains(df.getOWLAnnotationAssertionAxiom(assoc, referrer.getIRI(), target.getIRI())));
        assertFalse(axioms.contains(df.getOWLAnnotationAssertionAxiom(assoc, referrer.getIRI(), source.getIRI())));
    }

    // The retiring class's own definition must not be rewritten into a definition of the target.
    @Test
    public void sourceKeepsItsOwnDefinition() {
        OWLAxiom ownDefinition = df.getOWLEquivalentClassesAxiom(source,
                df.getOWLObjectIntersectionOf(other, df.getOWLObjectSomeValuesFrom(role, referrer)));
        Set<OWLAxiom> axioms = retarget(ownDefinition);
        assertTrue(axioms.contains(ownDefinition));
    }

    @Test
    public void unrelatedRestrictionIsUntouched() {
        OWLAxiom unrelated = df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectSomeValuesFrom(role, other));
        man.addAxiom(ont, unrelated);
        assertTrue(new ReferenceReplace(df, ont).retargetRefs(source, target).isEmpty());
    }

    // The target already being a parent of the source must not make the source its own parent.
    @Test
    public void sourceSubclassOfTargetIsDroppedNotTurnedIntoASelfParent() {
        Set<OWLAxiom> axioms = retarget(df.getOWLSubClassOfAxiom(target, source));
        assertFalse(axioms.contains(df.getOWLSubClassOfAxiom(target, target)));
    }

    @Test
    public void exactlyOneRemoveAndOneAddPerRetargetedAxiom() {
        man.addAxiom(ont, df.getOWLSubClassOfAxiom(referrer, df.getOWLObjectSomeValuesFrom(role, source)));
        List<OWLOntologyChange> changes = new ReferenceReplace(df, ont).retargetRefs(source, target);
        assertEquals(2, changes.size());
        assertTrue(changes.get(0).isRemoveAxiom());
        assertTrue(changes.get(1).isAddAxiom());
    }
}
