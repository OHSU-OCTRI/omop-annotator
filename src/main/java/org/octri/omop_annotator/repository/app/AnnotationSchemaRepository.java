package org.octri.omop_annotator.repository.app;

import org.octri.omop_annotator.domain.app.AnnotationSchema;
import org.springframework.data.repository.CrudRepository;

public interface AnnotationSchemaRepository extends CrudRepository<AnnotationSchema, Long> {
}
