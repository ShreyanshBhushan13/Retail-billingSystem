package in.hisabkitab.billingsoftware.service;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ForecastAndSegmentationTest {

    @Test
    void holtSeasonalPredictsUpwardTrendWithDayOfWeekPattern() {
        double[] series = new double[90];
        for (int i = 0; i < 90; i++) {
            double base = 1000.0 + i * 15.0;
            double dowFactor = (i % 7 == 5 || i % 7 == 6) ? 1.35 : 0.90;
            series[i] = base * dowFactor;
        }
        double nextDay = ForecastService.holtSeasonalPredictDay(series, 90, 1);
        double avg7 = ForecastService.holtSeasonalAverageNextDays(series, 90, 7);

        assertTrue(nextDay > 1500.0, "Expected Holt forecast to capture upward trend");
        assertTrue(avg7 > 1800.0, "Expected 7-day average forecast to stay above historical mean");
    }

    @Test
    void ridgeMlModelTrainsAndEvaluatesAgainstBaseline() {
        double[] series = new double[90];
        for (int i = 0; i < 90; i++) {
            double base = 1200.0 + i * 20.0;
            double dowFactor = (i % 7 == 5 || i % 7 == 6) ? 1.40 : 0.90;
            series[i] = base * dowFactor;
        }
        Double mlNextDay = ForecastService.ridgePredictDay(series, 90, 1);
        double baselineNextDay = ForecastService.holtSeasonalPredictDay(series, 90, 1);

        assertNotNull(mlNextDay, "Expected Ridge ML model to train on 90-day history");
        assertTrue(mlNextDay > 1500.0, "Expected Ridge ML prediction to capture level and trend");
        assertTrue(baselineNextDay > 1500.0, "Expected Holt baseline prediction to remain valid");
    }

    @Test
    void rfmKMeansClustersLoyalAndAtRiskSeparately() throws Exception {
        Class<?> rawClass = Class.forName("in.hisabkitab.billingsoftware.service.CustomerSegmentationService$RawRfm");
        var ctor = rawClass.getDeclaredConstructor();
        ctor.setAccessible(true);

        LocalDate today = LocalDate.now();
        Object vip = makeRaw(rawClass, ctor, "VIP Priya", "9876543201", today.minusDays(2), 18, 25000.0);
        Object loyal = makeRaw(rawClass, ctor, "Loyal Raj", "9876543202", today.minusDays(10), 8, 9000.0);
        Object recent = makeRaw(rawClass, ctor, "New Amit", "9876543203", today.minusDays(5), 2, 1200.0);
        Object dormant = makeRaw(rawClass, ctor, "Old Neha", "9876543204", today.minusDays(120), 1, 400.0);
        Object dormant2 = makeRaw(rawClass, ctor, "OldVikram", "9876543205", today.minusDays(140), 1, 350.0);

        Method clusterMethod = CustomerSegmentationService.class.getDeclaredMethod("clusterRfmCustomers", List.class, LocalDate.class);
        clusterMethod.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<CustomerSegmentationService.RfmCustomerPoint> result =
                (List<CustomerSegmentationService.RfmCustomerPoint>) clusterMethod.invoke(
                        null, List.of(vip, loyal, recent, dormant, dormant2), today);

        assertEquals(5, result.size());
        assertEquals("Loyal", result.get(0).segment());
        assertEquals("VIP Priya", result.get(0).name());
        assertEquals("At-Risk", result.get(result.size() - 1).segment());
    }

    private Object makeRaw(Class<?> rawClass, java.lang.reflect.Constructor<?> ctor,
                           String name, String phone, LocalDate lastDate, int freq, double monetary) throws Exception {
        Object o = ctor.newInstance();
        setField(rawClass, o, "key", phone);
        setField(rawClass, o, "name", name);
        setField(rawClass, o, "phone", phone);
        setField(rawClass, o, "lastOrderDate", lastDate);
        setField(rawClass, o, "frequency", freq);
        setField(rawClass, o, "monetary", monetary);
        return o;
    }

    private void setField(Class<?> cls, Object target, String name, Object val) throws Exception {
        var f = cls.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, val);
    }
}
