package org.octri.omop_annotator.repository.app;

import java.util.Optional;

import org.octri.omop_annotator.domain.app.SearchIndexJob;
import org.octri.omop_annotator.domain.app.SearchIndexJob.JobStatus;
import org.springframework.data.repository.CrudRepository;

public interface SearchIndexJobRepository extends CrudRepository<SearchIndexJob, Long> {

    Optional<SearchIndexJob> findByStatus(JobStatus started);
}