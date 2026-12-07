package gov.nih.nci.utils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLObjectIntersectionOf;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.model.RemoveAxiom;

/**
 * NCI content-editing rules that can be checked without the Protégé UI, so they are unit-testable
 * and shared by interactive saves and batch edits.
 */
public final class EditRules {

    private static final Pattern SPACE_RUN = Pattern.compile(" {2,}");

    private EditRules() {
    }

    /**
     * Collapses runs of spaces to one. In a definition a run directly after '.', '!' or '?' may keep
     * two spaces (sentence spacing).
     */
    public static String collapseSpaces(String value, boolean definition) {
        if (value == null) {
            return null;
        }
        Matcher m = SPACE_RUN.matcher(value);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            boolean afterSentence = definition && m.start() > 0
                    && ".!?".indexOf(value.charAt(m.start() - 1)) >= 0;
            m.appendReplacement(out, afterSentence ? "  " : " ");
        }
        m.appendTail(out);
        return out.toString();
    }

    public static boolean containsControlChars(String value) {
        if (value == null) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < 32) {
                return true;
            }
        }
        return false;
    }

    /** Only DEFINITION-like properties may contain '!' or '?'. */
    public static boolean hasDisallowedPunctuation(String value, boolean definition) {
        return !definition && value != null && (value.indexOf('!') >= 0 || value.indexOf('?') >= 0);
    }

    /**
     * A DEFINITION-like property is the configured definition property, or any property whose
     * configured qualifiers include the definition-source qualifier (e.g. ALT_DEFINITION).
     */
    public static boolean isDefinitionLike(OWLAnnotationProperty prop, OWLAnnotationProperty definition,
            Set<OWLAnnotationProperty> qualifiers, OWLAnnotationProperty defSource) {
        if (prop == null) {
            return false;
        }
        if (prop.equals(definition)) {
            return true;
        }
        return defSource != null && qualifiers != null && qualifiers.contains(defSource);
    }

    /**
     * Named superclasses (asserted parents and defined-class genus) that {@code subject} newly gains in
     * this change set; references an edit merely removes and re-adds are not counted.
     */
    public static Set<OWLClass> addedParents(OWLClass subject, List<? extends OWLOntologyChange> changes) {
        Set<OWLClass> parents = parentsIn(subject, axioms(changes, true));
        parents.removeAll(parentsIn(subject, axioms(changes, false)));
        return parents;
    }

    /** Named classes referenced inside restrictions that {@code subject} newly gains in this change set. */
    public static Set<OWLClass> addedRestrictionTargets(OWLClass subject, List<? extends OWLOntologyChange> changes) {
        Set<OWLClass> targets = restrictionTargetsIn(subject, axioms(changes, true));
        targets.removeAll(restrictionTargetsIn(subject, axioms(changes, false)));
        return targets;
    }

    private static Set<OWLClass> parentsIn(OWLClass subject, List<OWLAxiom> axioms) {
        Set<OWLClass> parents = new LinkedHashSet<>();
        for (OWLAxiom ax : axioms) {
            if (ax instanceof OWLSubClassOfAxiom) {
                OWLSubClassOfAxiom sc = (OWLSubClassOfAxiom) ax;
                if (sc.getSubClass().equals(subject) && !sc.getSuperClass().isAnonymous()) {
                    parents.add(sc.getSuperClass().asOWLClass());
                }
            }
            else if (ax instanceof OWLEquivalentClassesAxiom) {
                OWLEquivalentClassesAxiom eq = (OWLEquivalentClassesAxiom) ax;
                if (eq.contains(subject)) {
                    for (OWLClassExpression ce : eq.getClassExpressionsMinus(subject)) {
                        if (ce instanceof OWLObjectIntersectionOf) {
                            for (OWLClassExpression op : ((OWLObjectIntersectionOf) ce).getOperands()) {
                                if (!op.isAnonymous()) {
                                    parents.add(op.asOWLClass());
                                }
                            }
                        }
                    }
                }
            }
        }
        return parents;
    }

    private static Set<OWLClass> restrictionTargetsIn(OWLClass subject, List<OWLAxiom> axioms) {
        Set<OWLClass> targets = new LinkedHashSet<>();
        for (OWLAxiom ax : axioms) {
            if (ax instanceof OWLSubClassOfAxiom) {
                OWLSubClassOfAxiom sc = (OWLSubClassOfAxiom) ax;
                if (sc.getSubClass().equals(subject) && sc.getSuperClass().isAnonymous()) {
                    addNestedClasses(sc.getSuperClass(), targets);
                }
            }
            else if (ax instanceof OWLEquivalentClassesAxiom) {
                OWLEquivalentClassesAxiom eq = (OWLEquivalentClassesAxiom) ax;
                if (eq.contains(subject)) {
                    for (OWLClassExpression ce : eq.getClassExpressionsMinus(subject)) {
                        if (ce instanceof OWLObjectIntersectionOf) {
                            for (OWLClassExpression op : ((OWLObjectIntersectionOf) ce).getOperands()) {
                                if (op.isAnonymous()) {
                                    addNestedClasses(op, targets);
                                }
                            }
                        }
                        else if (ce.isAnonymous()) {
                            addNestedClasses(ce, targets);
                        }
                    }
                }
            }
        }
        return targets;
    }

    /** Classes in {@code candidates} that fail {@code allowed}, in encounter order. */
    public static List<OWLClass> violations(Set<OWLClass> candidates, Predicate<OWLClass> allowed) {
        List<OWLClass> bad = new ArrayList<>();
        for (OWLClass c : candidates) {
            if (!allowed.test(c)) {
                bad.add(c);
            }
        }
        return bad;
    }

    /** Annotation assertions added on {@code subject} in this change set. */
    public static List<OWLAnnotationAssertionAxiom> addedAnnotations(OWLClass subject,
            List<? extends OWLOntologyChange> changes) {
        List<OWLAnnotationAssertionAxiom> out = new ArrayList<>();
        for (OWLAxiom ax : axioms(changes, true)) {
            if (ax instanceof OWLAnnotationAssertionAxiom
                    && ((OWLAnnotationAssertionAxiom) ax).getSubject().equals(subject.getIRI())) {
                out.add((OWLAnnotationAssertionAxiom) ax);
            }
        }
        return out;
    }

    /** Subjects (classes) of axioms added in this change set. */
    public static Set<OWLClass> editedClasses(List<? extends OWLOntologyChange> changes) {
        Set<OWLClass> classes = new LinkedHashSet<>();
        for (OWLAxiom ax : axioms(changes, true)) {
            if (ax instanceof OWLSubClassOfAxiom) {
                OWLClassExpression sub = ((OWLSubClassOfAxiom) ax).getSubClass();
                if (!sub.isAnonymous()) {
                    classes.add(sub.asOWLClass());
                }
            }
            else if (ax instanceof OWLEquivalentClassesAxiom) {
                classes.addAll(((OWLEquivalentClassesAxiom) ax).getNamedClasses());
            }
        }
        return classes;
    }

    private static List<OWLAxiom> axioms(List<? extends OWLOntologyChange> changes, boolean added) {
        List<OWLAxiom> out = new ArrayList<>();
        if (changes != null) {
            for (OWLOntologyChange ch : changes) {
                if (added ? ch instanceof AddAxiom : ch instanceof RemoveAxiom) {
                    out.add(ch.getAxiom());
                }
            }
        }
        return out;
    }

    private static void addNestedClasses(OWLClassExpression ce, Set<OWLClass> into) {
        for (OWLClass c : ce.getClassesInSignature()) {
            if (!c.isOWLThing() && !c.isOWLNothing()) {
                into.add(c);
            }
        }
    }
}
