import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentContainer;

public class Launcher {

    public static void main(String[] args) throws Exception {


        Runtime rt = Runtime.instance();

        Profile mainProfile = new ProfileImpl();
        mainProfile.setParameter(Profile.GUI, "true");
        mainProfile.setParameter(Profile.PLATFORM_ID, "sum-platform");

        AgentContainer mainContainer = rt.createMainContainer(mainProfile);
        System.out.println("=== Main Container запущен ===");

        Thread.sleep(1500);


        Profile periphProfile = new ProfileImpl();
        periphProfile.setParameter(Profile.MAIN_HOST, "localhost");
        periphProfile.setParameter(Profile.MAIN_PORT, "1099");
        periphProfile.setParameter(Profile.CONTAINER_NAME, "agents-container");

        AgentContainer agentsContainer = rt.createAgentContainer(periphProfile);
        System.out.println("=== Peripheral Container 'agents-container' подключён к main ===");


        agentsContainer.createNewAgent("calc1", "CalculatorAgent", null).start();
        agentsContainer.createNewAgent("calc2", "CalculatorAgent", null).start();
        agentsContainer.createNewAgent("calc3", "CalculatorAgent", null).start();

        agentsContainer.createNewAgent("coordA", "CoordinatorAgent", null).start();
        agentsContainer.createNewAgent("coordB", "CoordinatorAgent", null).start();

        agentsContainer.createNewAgent("custA", "CustomerAgent",
                new Object[] { "coordA,coordB", 3, 1, 200 }).start();
        agentsContainer.createNewAgent("custB", "CustomerAgent",
                new Object[] { "coordA,coordB", 3, 1, 200 }).start();

        System.out.println("=== Агенты запущены в peripheral container ===");
    }
}