package gov.nih.nci.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.BeforeClass;
import org.junit.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotation;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

import gov.nih.nci.ui.NCIEditTabConstants;

/** G1/G3/G23 (one NCI PT/AQ/HD FULL_SYN) and the NCI definition-source check. */
public class NCIPropertyCheckTest {

    private static final String NS = "http://ncicb.nci.nih.gov/xml/owl/EVS/Thesaurus.owl#";
    private static final OWLDataFactory DF = OWLManager.getOWLDataFactory();
    private static final OWLAnnotationProperty FULL_SYN = prop("P90");

    private final NCIPropertyCheck check = new NCIPropertyCheck();
    private final OWLClass cls = DF.getOWLClass(IRI.create(NS + "C1"));

    // These normally come from the server's project configuration.
    @BeforeClass
    public static void configure() {
        NCIEditTabConstants.SYN_TYPE = prop("P383");
        NCIEditTabConstants.SYN_SOURCE = prop("P384");
        NCIEditTabConstants.DEF_SOURCE = prop("P378");
    }

    private static OWLAnnotationProperty prop(String code) {
        return DF.getOWLAnnotationProperty(IRI.create(NS + code));
    }

    private OWLAnnotationAssertionAxiom fullSyn(String value, String type, String source) {
        Set<OWLAnnotation> quals = new HashSet<>();
        quals.add(DF.getOWLAnnotation(NCIEditTabConstants.SYN_TYPE, DF.getOWLLiteral(type)));
        quals.add(DF.getOWLAnnotation(NCIEditTabConstants.SYN_SOURCE, DF.getOWLLiteral(source)));
        return DF.getOWLAnnotationAssertionAxiom(FULL_SYN, cls.getIRI(), DF.getOWLLiteral(value), quals);
    }

    private OWLOntology ontologyWith(OWLAnnotationAssertionAxiom... axioms) throws Exception {
        OWLOntologyManager man = OWLManager.createOWLOntologyManager();
        OWLOntology ont = man.createOntology();
        for (OWLAnnotationAssertionAxiom ax : axioms) {
            man.addAxiom(ont, ax);
        }
        return ont;
    }

    @Test
    public void ptAqAndHdFromNciAreEquivalentPreferredTerms() {
        assertTrue(check.isQualsPTNCI(fullSyn("x", "PT", "NCI")));
        assertTrue(check.isQualsPTNCI(fullSyn("x", "AQ", "NCI")));
        assertTrue(check.isQualsPTNCI(fullSyn("x", "HD", "NCI")));
        assertFalse(check.isQualsPTNCI(fullSyn("x", "SY", "NCI")));
        assertFalse(check.isQualsPTNCI(fullSyn("x", "PT", "FDA")));
    }

    @Test
    public void exactlyOneNciPreferredTermIsSavableAndReturnsItsValue() throws Exception {
        OWLOntology ont = ontologyWith(fullSyn("Lung Cancer", "PT", "NCI"), fullSyn("Lung Ca", "SY", "NCI"),
                fullSyn("Lung Neoplasm", "PT", "FDA"));
        List<String> message = new ArrayList<>();
        assertTrue(check.isFullSynSavable(cls, ont, FULL_SYN, message));
        assertEquals("Lung Cancer", message.get(0));
    }

    @Test
    public void missingNciPreferredTermIsNotSavable() throws Exception {
        OWLOntology ont = ontologyWith(fullSyn("Lung Ca", "SY", "NCI"));
        assertFalse(check.isFullSynSavable(cls, ont, FULL_SYN, new ArrayList<>()));
    }

    @Test
    public void twoNciPreferredTermsAreNotSavable() throws Exception {
        OWLOntology ont = ontologyWith(fullSyn("Lung Cancer", "PT", "NCI"), fullSyn("Lung Carcinoma", "AQ", "NCI"));
        assertFalse(check.isFullSynSavable(cls, ont, FULL_SYN, new ArrayList<>()));
    }

    @Test
    public void recognisesNciPreferredTermFromBatchQualifiers() {
        Map<String, String> quals = new HashMap<>();
        quals.put("P383", "PT");
        quals.put("P384", "NCI");
        assertTrue(check.isNCIPtFullSyn("P90", quals));
        quals.put("P384", "FDA");
        assertFalse(check.isNCIPtFullSyn("P90", quals));
        assertFalse(check.isNCIPtFullSyn("P90", new HashMap<>()));
    }

    @Test
    public void definitionSourceNciIsCaseInsensitive() {
        Set<OWLAnnotation> quals = new HashSet<>();
        quals.add(DF.getOWLAnnotation(NCIEditTabConstants.DEF_SOURCE, DF.getOWLLiteral("nci")));
        OWLAnnotationAssertionAxiom def = DF.getOWLAnnotationAssertionAxiom(prop("P97"), cls.getIRI(),
                DF.getOWLLiteral("A definition."), quals);
        assertTrue(check.isDefNCI(def));
    }
}
