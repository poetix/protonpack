package com.codepoetics.protonpack.stateful;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.stream.Stream;

import static com.codepoetics.protonpack.SpliteratorCharacteristicsTest.check;

public class StatefulSpliteratorCharacteristicsTest {

    @Test
    public void reportedCharacteristicsHoldWhenTheMachineEmitsFinalOutputs() {
        StateMachine<Integer, Integer, Integer> sumThenTotal = StateMachine.create(
                () -> 0, (total, i) -> Transition.to(total + i), total -> false, total -> Stream.of(total));

        check(StatefulSpliterator.over(Arrays.asList(1, 2, 3).stream(), sumThenTotal), true);
    }

    @Test
    public void reportedCharacteristicsHoldWhenTheMachineStopsEarly() {
        check(StatefulSpliterator.over(Arrays.asList(1, 2, 3, 4).stream(), StateMachines.checkingSubset(Collections.singleton(2))), true);
    }
}
