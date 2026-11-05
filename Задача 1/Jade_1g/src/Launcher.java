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

        Profile periph = new ProfileImpl();
        periph.setParameter(Profile.MAIN_HOST, "localhost");
        periph.setParameter(Profile.MAIN_PORT, "1099");
        periph.setParameter(Profile.CONTAINER_NAME, "agents-container");
        AgentContainer agents = rt.createAgentContainer(periph);
        System.out.println("=== Peripheral Container подключён ===");

        agents.createNewAgent("calc1", "CalculatorAgent", null).start();
        agents.createNewAgent("calc2", "CalculatorAgent", null).start();
        agents.createNewAgent("calc3", "CalculatorAgent", null).start();

        agents.createNewAgent("custA", "CustomerAgent",
                new Object[] { 3, 1, 200 }).start();
        agents.createNewAgent("custB", "CustomerAgent",
                new Object[] { 3, 1, 200 }).start();

        System.out.println("=== Агенты запущены. Ждём выборов координатора ===");
    }
}