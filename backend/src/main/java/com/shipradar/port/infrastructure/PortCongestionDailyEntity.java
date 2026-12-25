package com.shipradar.port.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** Congestion of one port on one day, from one source. */
@Entity
@Table(name = "port_congestion_daily")
class PortCongestionDailyEntity {

    @EmbeddedId
    Key key;

    Integer vesselsWaiting;

    Double medianWaitHours;

    Integer portwatchCalls;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;

    @Embeddable
    record Key(String portLocode, LocalDate day, String source) {
    }
}
