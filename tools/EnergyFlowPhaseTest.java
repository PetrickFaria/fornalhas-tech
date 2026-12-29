import br.com.petrick.fornalhastech.client.EnergyFlowPhase;

public class EnergyFlowPhaseTest {
    static void close(double actual, double expected) {
        if (Math.abs(actual - expected) > 1e-8) throw new AssertionError(actual + " != " + expected);
    }

    public static void main(String[] args) {
        if (EnergyFlowPhase.FRAMES != 24) throw new AssertionError("Expected 24 animation frames");
        if (EnergyFlowPhase.ACTIVE_CYCLE_TICKS != 40.0 || EnergyFlowPhase.IDLE_CYCLE_TICKS != 60.0) {
            throw new AssertionError("Unexpected animation cycle duration");
        }

        EnergyFlowPhase idle = new EnergyFlowPhase();
        idle.sample(0, false);
        close(idle.sample(60, false), 0);
        close(idle.sample(60 + 60.0 / 24.0, false), 1);

        EnergyFlowPhase active = new EnergyFlowPhase();
        active.sample(0, true);
        close(active.sample(40.0 / 24.0, true), 1);
        close(active.sample(80.0 / 24.0, true), 2);
        close(active.sample(40, true), 0);

        EnergyFlowPhase switched = new EnergyFlowPhase();
        switched.sample(0, false);
        close(switched.sample(30, false), 12.0);
        close(switched.sample(30, true), 12.0); // switch does not jump the phase
        close(switched.sample(30 + 40.0 / 24.0, true), 13.0);
        close(switched.sample(30 + 40.0 / 24.0, true), 13.0); // repeated render pass

        EnergyFlowPhase[] many = new EnergyFlowPhase[100];
        for (int i = 0; i < many.length; i++) {
            many[i] = new EnergyFlowPhase();
            many[i].sample(0, i % 2 == 0);
        }
        for (int i = 0; i < many.length; i++) {
            close(many[i].sample(i % 2 == 0 ? 40 : 60, i % 2 == 0), 0);
        }
        System.out.println("PASS: 24 frames, 60/40 tick cycle durations, seamless state transitions, and independent clocks.");
    }
}
