package org.octri.omop_annotator.repository.app;

import java.util.List;

import org.octri.omop_annotator.domain.app.Pin;
import org.springframework.data.repository.ListCrudRepository;

public interface PinRepository extends ListCrudRepository<Pin, Long> {

    List<Pin> findByUserIdAndPoolEntryId(Long userId, Long poolEntryId);

    List<Pin> findAllByPoolEntryPoolId(Long poolId);
}