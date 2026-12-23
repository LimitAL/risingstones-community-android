package fixture;

import java.lang.reflect.Proxy;
import java.util.Collections;
import kotlin.coroutines.Continuation;
import top.cxmeow.risingstones.feature.personaldata.domain.*;

public final class LegacyConsumer {
    public static void main(String[] args) {
        PersonalDataMetric metric = new PersonalDataMetric("succ_rate", "84.5", PersonalDataMetricUnit.Percent);
        PersonalDataMetric copied = metric.copy("succ_rate", "85", PersonalDataMetricUnit.Percent);
        if (!copied.getValue().equals("85") || !metric.getValue().equals("84.5")) throw new AssertionError("metric ABI");
        PersonalDataBoardContent expected = new PersonalDataBoardContent(PersonalDataBoard.Fishing, Collections.singletonList(metric), Collections.emptyList(), Collections.emptyList(), java.time.Instant.EPOCH);
        PersonalDataService service = (PersonalDataService) Proxy.newProxyInstance(PersonalDataService.class.getClassLoader(), new Class<?>[]{PersonalDataService.class}, (proxy, method, arguments) -> {
            if (method.getName().equals("fetchBoardContent")) return expected;
            throw new AssertionError(method);
        });
        Object result = service.fetchBoardContent(PersonalDataBoard.Fishing, (Continuation<? super PersonalDataBoardContent>) null);
        if (result != expected) throw new AssertionError("fetch ABI");
        System.out.println("Legacy consumer linked and executed against replacement domain AAR");
    }
}
