package org.octri.omop_annotator.repository.app;

import java.util.List;

import org.octri.omop_annotator.domain.app.Pool;
import org.springframework.data.repository.ListCrudRepository;

public interface PoolRepository extends ListCrudRepository<Pool, Long> {

	Long countByAnnotationSchemaId(Long id);

	List<Pool> findByTopicSetId(Long id);
}
