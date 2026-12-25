package com.shipradar.risk.application;

import com.shipradar.risk.domain.TrainedModel;

public interface ModelRegistry {

    /** @return false when this version is recorded already. It then stays as it is */
    boolean add(TrainedModel model);
}
