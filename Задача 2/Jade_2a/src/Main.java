import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentContainer;
import jade.wrapper.AgentController;

public class Main {

    // Граф: имя агента -> соседи
    //   A — B — D
    //   |       |
    //   C — — — E
    private static final String[][] GRAPH = {
            // { имя, сосед1, сосед2, ... }
            { "A", "B", "C" },
            { "B", "A", "D" },
            { "C", "A", "E" },
            { "D", "B", "E" },
            { "E", "C", "D" },
    };

    public static void main(String[] args) throws Exception {

        Runtime rt = Runtime.instance();
        Profile profile = new ProfileImpl();
        profile.setParameter(Profile.GUI, "true");            // включить RMA-окно
        profile.setParameter(Profile.MAIN_HOST, "localhost");
        AgentContainer container = rt.createMainContainer(profile);

        for (String[] node : GRAPH) {
            // Аргументы: первым идёт имя самого агента, дальше — соседи
            // (NodeAgent.setup() начинает читать соседей с индекса 1)
            Object[] nodeArgs = node;
            AgentController ac = container.createNewAgent(
                    node[0],                       // локальное имя
                    NodeAgent.class.getName(),
                    nodeArgs);
            ac.start();
        }

        Thread.sleep(1000);

        Object[] initArgs = { "A", "D" };
        AgentController initiator = container.createNewAgent(
                "initiator",
                InitiatorAgent.class.getName(),
                initArgs);
        initiator.start();
    }
}