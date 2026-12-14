package com.rased.monitoring.application;

import com.rased.monitoring.api.MonitoringApi;
import com.rased.monitoring.api.MonitoringResult;
import com.rased.monitoring.api.PaymentActivity;
import com.rased.monitoring.domain.CustomerHistory;
import com.rased.monitoring.domain.RecordedPayment;
import com.rased.monitoring.domain.RuleSet;
import com.rased.monitoring.port.CounterStore;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

/** Records the payment in the customer's counters, then runs the current rule set (US-18). */
@Service
public class MonitoringService implements MonitoringApi {

    private final RuleSet rules;
    private final CounterStore counters;
    private final MeterRegistry meters;

    public MonitoringService(RuleSet rules, CounterStore counters, MeterRegistry meters) {
        this.rules = rules;
        this.counters = counters;
        this.meters = meters;
    }

    @Override
    public MonitoringResult evaluate(PaymentActivity activity) {
        var recorded = new RecordedPayment(activity.paymentId(), activity.amount(), activity.currency(), activity.at());
        CustomerHistory history =
                counters.recordAndRead(activity.customer(), recorded, activity.creditorCountry(), rules.lookback());
        MonitoringResult result = rules.evaluate(activity, history);
        result.hits()
                .forEach(hit -> meters.counter("rased.monitoring.rule.hits", "rule", hit.rule())
                        .increment());
        return result;
    }
}
