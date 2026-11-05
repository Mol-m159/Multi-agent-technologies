import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentContainer;
import jade.wrapper.AgentController;

public class Main {

    private static final String[][] GRAPH = {
            { "A", "B", "C", "E" },
            { "B", "A", "C", "D" },
            { "C", "A", "B", "D" },
            { "D", "B", "C" },
            { "E", "A" },
    };

    public static void main(String[] args) throws Exception {

        Runtime rt = Runtime.instance();
        Profile mainProfile = new ProfileImpl();
        mainProfile.setParameter(Profile.GUI, "true");
        mainProfile.setParameter(Profile.MAIN_HOST, "localhost");
        mainProfile.setParameter(Profile.MAIN_PORT, "1099");
        AgentContainer mainContainer = rt.createMainContainer(mainProfile);

        Profile childProfile = new ProfileImpl();
        childProfile.setParameter(Profile.MAIN_HOST, "localhost");
        childProfile.setParameter(Profile.MAIN_PORT, "1099");
        childProfile.setParameter(Profile.CONTAINER_NAME, "NodesContainer");
        AgentContainer nodesContainer = rt.createAgentContainer(childProfile);

        for (String[] node : GRAPH) {
            AgentController ac = nodesContainer.createNewAgent(
                    node[0],
                    NodeAgent.class.getName(),
                    node);
            ac.start();
        }
        Object[] initArgs = { "A", "D" };
        AgentController initiator = nodesContainer.createNewAgent(
                "initiator",
                InitiatorAgent.class.getName(),
                initArgs);
        initiator.start();
    }
}