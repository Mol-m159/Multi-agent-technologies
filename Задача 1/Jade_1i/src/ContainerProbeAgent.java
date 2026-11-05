
import jade.core.Agent;
import jade.core.Location;

public class ContainerProbeAgent extends Agent {

    public static volatile Location containerLocation = null;

    @Override
    protected void setup() {
        containerLocation = here();
        System.out.println("Probe: Location целевого контейнера = " + containerLocation);
        doDelete();   // больше не нужен
    }
}