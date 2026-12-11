package org.octri.omop_annotator.repository.omop;

import org.octri.omop_annotator.domain.omop.Concept;
import org.springframework.data.repository.CrudRepository;

public interface ConceptRepository extends CrudRepository<Concept, Integer> {
}
