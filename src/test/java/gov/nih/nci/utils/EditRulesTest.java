package gov.nih.nci.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.RemoveAxiom;

public class EditRulesTest {

    private static final String NS = "http://ncicb.nci.nih.gov/xml/owl/EVS/Thesaurus.owl#";

    private final OWLDataFactory df = OWLManager.getOWLDataFactory();
    private final OWLOntology ont = createOntology();

    private final OWLClass cls = cls("C1");
    private final OWLClass parent = cls("C2");
    private final OWLClass other = cls("C3");
    private final OWLClass filler = cls("C4");
    private final OWLObjectProperty role = df.getOWLObjectProperty(IRI.create(NS + "R100"));

    private static OWLOntology createOntology() {
        try {
            return OWLManager.createOWLOntologyManager().createOntology();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private OWLClass cls(String code) {
        return df.getOWLClass(IRI.create(NS + code));
    }

    private OWLAnnotationProperty prop(String code) {
        return df.getOWLAnnotationProperty(IRI.create(NS + code));
    }

    private OWLOntologyChange add(OWLAxiom ax) {
        return new AddAxiom(ont, ax);
    }

    private OWLOntologyChange remove(OWLAxiom ax) {
        return new RemoveAxiom(ont, ax);
    }

    // --- G18 / G20: spaces -------------------------------------------------------------------

    @Test
    public void collapsesRepeatedSpacesInProperties() {
        assertEquals("a b c", EditRules.collapseSpaces("a  b     c", false));
    }

    @Test
    public void propertiesCollapseSpacesEvenAfterSentencePunctuation() {
        assertEquals("End. Next", EditRules.collapseSpaces("End.  Next", false));
    }

    @Test
    public void definitionsKeepSentenceSpacing() {
        assertEquals("One.  Two!  Three?  Four", EditRules.collapseSpaces("One.  Two!     Three?  Four", true));
    }

    @Test
    public void definitionsCollapseOtherRuns() {
        assertEquals("a b, c", EditRules.collapseSpaces("a   b,  c", true));
    }

    @Test
    public void singleSpacesAndNullAreUnchanged() {
        assertEquals("a b", EditRules.collapseSpaces("a b", false));
        assertEquals(null, EditRules.collapseSpaces(null, true));
    }

    // --- G22: punctuation and control characters --------------------------------------------

    @Test
    public void onlyDefinitionsMayContainBangOrQuestion() {
        assertTrue(EditRules.hasDisallowedPunctuation("What?", false));
        assertTrue(EditRules.hasDisallowedPunctuation("Wow!", false));
        assertFalse(EditRules.hasDisallowedPunctuation("What?", true));
        assertFalse(EditRules.hasDisallowedPunctuation("plain value", false));
        assertFalse(EditRules.hasDisallowedPunctuation(null, false));
    }

    @Test
    public void detectsControlCharacters() {
        assertTrue(EditRules.containsControlChars("tab\there"));
        assertTrue(EditRules.containsControlChars("new\nline"));
        assertFalse(EditRules.containsControlChars("plain ascii ~"));
        assertFalse(EditRules.containsControlChars(null));
    }

    @Test
    public void definitionLikeIsTheDefinitionOrAnyPropertyWithADefinitionSource() {
        OWLAnnotationProperty definition = prop("P97");
        OWLAnnotationProperty altDefinition = prop("P325");
        OWLAnnotationProperty fullSyn = prop("P90");
        OWLAnnotationProperty defSource = prop("P378");
        Set<OWLAnnotationProperty> altQualifiers = new HashSet<>(Arrays.asList(defSource, prop("P381")));
        Set<OWLAnnotationProperty> synQualifiers = new HashSet<>(Arrays.asList(prop("P383"), prop("P384")));

        assertTrue(EditRules.isDefinitionLike(definition, definition, null, defSource));
        assertTrue(EditRules.isDefinitionLike(altDefinition, definition, altQualifiers, defSource));
        assertFalse(EditRules.isDefinitionLike(fullSyn, definition, synQualifiers, defSource));
        assertFalse(EditRules.isDefinitionLike(fullSyn, definition, null, defSource));
        assertFalse(EditRules.isDefinitionLike(null, definition, altQualifiers, defSource));
    }

    // --- G11 / G13: parents -----------------------------------------------------------------

    @Test
    public void findsAddedAssertedParent() {
        List<OWLOntologyChange> changes = Collections.singletonList(add(df.getOWLSubClassOfAxiom(cls, parent)));
        assertEquals(Collections.singleton(parent), EditRules.addedParents(cls, changes));
    }

    @Test
    public void findsAddedDefinedClassGenus() {
        OWLAxiom def = df.getOWLEquivalentClassesAxiom(cls,
                df.getOWLObjectIntersectionOf(parent, df.getOWLObjectSomeValuesFrom(role, filler)));
        assertEquals(Collections.singleton(parent), EditRules.addedParents(cls, Collections.singletonList(add(def))));
    }

    @Test
    public void detectsSelfParent() {
        List<OWLOntologyChange> changes = Collections.singletonList(add(df.getOWLSubClassOfAxiom(cls, cls)));
        assertTrue(EditRules.addedParents(cls, changes).contains(cls));
    }

    @Test
    public void ignoresParentsOfOtherClassesAndRemovals() {
        List<OWLOntologyChange> changes = Arrays.asList(
                add(df.getOWLSubClassOfAxiom(other, parent)),
                remove(df.getOWLSubClassOfAxiom(cls, other)));
        assertTrue(EditRules.addedParents(cls, changes).isEmpty());
    }

    @Test
    public void reAddedParentIsNotNew() {
        OWLAxiom ax = df.getOWLSubClassOfAxiom(cls, parent);
        assertTrue(EditRules.addedParents(cls, Arrays.asList(remove(ax), add(ax))).isEmpty());
    }

    // --- G12: restriction targets -----------------------------------------------------------

    @Test
    public void findsFillerOfAddedRestriction() {
        OWLAxiom ax = df.getOWLSubClassOfAxiom(cls, df.getOWLObjectSomeValuesFrom(role, filler));
        assertEquals(Collections.singleton(filler),
                EditRules.addedRestrictionTargets(cls, Collections.singletonList(add(ax))));
    }

    @Test
    public void findsFillerInsideDefinedClassButNotTheGenus() {
        OWLAxiom def = df.getOWLEquivalentClassesAxiom(cls,
                df.getOWLObjectIntersectionOf(parent, df.getOWLObjectSomeValuesFrom(role, filler)));
        assertEquals(Collections.singleton(filler),
                EditRules.addedRestrictionTargets(cls, Collections.singletonList(add(def))));
    }

    @Test
    public void findsFillersInRoleGroups() {
        OWLAxiom group = df.getOWLSubClassOfAxiom(cls, df.getOWLObjectIntersectionOf(
                df.getOWLObjectSomeValuesFrom(role, filler), df.getOWLObjectSomeValuesFrom(role, other)));
        assertEquals(new HashSet<>(Arrays.asList(filler, other)),
                EditRules.addedRestrictionTargets(cls, Collections.singletonList(add(group))));
    }

    @Test
    public void editingARestrictionOnlyReportsTheNewFiller() {
        OWLAxiom before = df.getOWLSubClassOfAxiom(cls, df.getOWLObjectSomeValuesFrom(role, filler));
        OWLAxiom after = df.getOWLSubClassOfAxiom(cls, df.getOWLObjectSomeValuesFrom(role, other));
        assertEquals(Collections.singleton(other),
                EditRules.addedRestrictionTargets(cls, Arrays.asList(remove(before), add(after))));
    }

    @Test
    public void namedParentsAreNotRestrictionTargets() {
        List<OWLOntologyChange> changes = Collections.singletonList(add(df.getOWLSubClassOfAxiom(cls, parent)));
        assertTrue(EditRules.addedRestrictionTargets(cls, changes).isEmpty());
    }

    // --- shared helpers ----------------------------------------------------------------------

    @Test
    public void violationsKeepsEncounterOrder() {
        Set<OWLClass> candidates = new LinkedHashSet<>(Arrays.asList(parent, other, filler));
        assertEquals(Arrays.asList(parent, filler), EditRules.violations(candidates, c -> c.equals(other)));
    }

    @Test
    public void editedClassesAreSubjectsOfAddedLogicalAxioms() {
        List<OWLOntologyChange> changes = Arrays.asList(
                add(df.getOWLSubClassOfAxiom(cls, parent)),
                add(df.getOWLEquivalentClassesAxiom(other, df.getOWLObjectIntersectionOf(parent, filler))),
                remove(df.getOWLSubClassOfAxiom(filler, parent)));
        assertEquals(new LinkedHashSet<>(Arrays.asList(cls, other)), EditRules.editedClasses(changes));
    }
}
