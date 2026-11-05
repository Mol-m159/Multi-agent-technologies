import jade.core.Agent;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.FSMBehaviour;
import jade.core.behaviours.OneShotBehaviour;
import jade.core.behaviours.ThreadedBehaviourFactory;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class CalculatorAgent extends Agent {

    public static final String SERVICE_TYPE = "sum-calculator";
    public static final String SERVICE_NAME = "sum";

    public static final String ST_WAIT = "WAITING";
    public static final String ST_COMP = "COMPUTING";

    private final ThreadedBehaviourFactory tbf = new ThreadedBehaviourFactory();

    private volatile boolean isCoordinator = false;
    private volatile ElectionBehaviour currentElection = null;

    public synchronized boolean isElectionInProgress() {
        return currentElection != null;
    }

    public synchronized void startElectionIfIdle() {
        if (currentElection != null) return;
        currentElection = new ElectionBehaviour(this);
        addBehaviour(currentElection);
    }


    public final java.util.Set<String> pendingElections =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    public static class SharedState {
        ACLMessage pending;
    }

    @Override
    protected void setup() {
        System.out.println("Вычислитель " + getLocalName() + " запущен");

        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType(SERVICE_TYPE);
        sd.setName(SERVICE_NAME);
        dfd.addServices(sd);
        try { DFService.register(this, dfd); }
        catch (FIPAException e) { e.printStackTrace(); doDelete(); return; }


        SharedState shared = new SharedState();
        FSMBehaviour fsm = new FSMBehaviour(this);
        fsm.registerFirstState(new WaitingState(this, shared), ST_WAIT);
        fsm.registerState     (new ComputingState(this, shared), ST_COMP);
        fsm.registerTransition(ST_WAIT, ST_COMP, 0);
        fsm.registerTransition(ST_COMP, ST_WAIT, 0);
        addBehaviour(fsm);

        addBehaviour(new KillSwitchBehaviour(this));

        addBehaviour(new ElectionTriggerBehaviour(this));
        startElection();
    }


    @Override
    protected void takeDown() {
        try { DFService.deregister(this); }
        catch (FIPAException e) { e.printStackTrace(); }
        try { tbf.interrupt(); } catch (Exception ignored) { }
        System.out.println(getLocalName() + ": остановлен (isCoordinator=" +
                isCoordinator + ")");
    }

    ThreadedBehaviourFactory getThreadedBehaviourFactory() { return tbf; }


    public boolean isCoordinator() { return isCoordinator; }

    public void setCoordinator(boolean v) { isCoordinator = v; }

    private volatile boolean excludeFromNextElection = false;

    public boolean isExcludedFromNextElection() { return excludeFromNextElection; }
    public void setExcludeFromNextElection(boolean v) { excludeFromNextElection = v; }

    public synchronized void startElection() {
        if (currentElection != null) {
            System.out.println(getLocalName() +
                    ": выборы уже идут");
            return;
        }
        currentElection = new ElectionBehaviour(this);
        addBehaviour(currentElection);
    }

    public synchronized void currentElectionFinished(ElectionBehaviour b) {
        if (currentElection == b) currentElection = null;
        removeBehaviour(b);
    }


    public void becomeCoordinator() {
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());

        ServiceDescription calcSd = new ServiceDescription();
        calcSd.setType(SERVICE_TYPE);
        calcSd.setName(SERVICE_NAME);
        dfd.addServices(calcSd);

        ServiceDescription coordSd = new ServiceDescription();
        coordSd.setType(CoordinatorAgent.COORDINATOR_SERVICE_TYPE);
        coordSd.setName(CoordinatorAgent.COORDINATOR_SERVICE_NAME);
        dfd.addServices(coordSd);

        try {
            DFService.modify(this, dfd);
            System.out.println(getLocalName() +
                    ": DF-описание обновлено" +
                    CoordinatorAgent.COORDINATOR_SERVICE_TYPE);
        } catch (FIPAException e) {
            try { DFService.deregister(this); } catch (FIPAException ignored) { }
            try { DFService.register(this, dfd); }
            catch (FIPAException e2) { e2.printStackTrace(); return; }
        }

        isCoordinator = true;
        CoordinatorAgent.startCoordinatorLogic(this);
    }

    public void deregisterCoordinatorService() {
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription calcSd = new ServiceDescription();
        calcSd.setType(SERVICE_TYPE);
        calcSd.setName(SERVICE_NAME);
        dfd.addServices(calcSd);

        try {
            DFService.modify(this, dfd);
            System.out.println(getLocalName() +
                    ": сервис sum-coordinator удалён из DF");
        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }


    private static class WaitingState extends Behaviour {
        private final CalculatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;
        WaitingState(CalculatorAgent a, SharedState s) { super(a); agent = a; shared = s; }

        @Override public void action() {
            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchLanguage("sum"));
            ACLMessage msg = agent.receive(mt);
            if (msg == null) { block(); return; }
            shared.pending = msg;
            finished = true;
        }
        @Override public boolean done() { return finished; }
        @Override public void reset() { finished = false; super.reset(); }
    }

    private static class ComputingState extends Behaviour {
        private final CalculatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;
        ComputingState(CalculatorAgent a, SharedState s) { super(a); agent = a; shared = s; }

        @Override public void action() {
            if (shared.pending == null) { finished = true; return; }
            ACLMessage req = shared.pending;
            shared.pending = null;
            Behaviour task = new ComputeTask(agent, req);
            agent.addBehaviour(agent.getThreadedBehaviourFactory().wrap(task));
            finished = true;
        }
        @Override public boolean done() { return finished; }
        @Override public void reset() { finished = false; super.reset(); }
    }

    static class ComputeTask extends OneShotBehaviour {
        private final CalculatorAgent agent;
        private final ACLMessage request;
        ComputeTask(CalculatorAgent a, ACLMessage r) { super(a); agent = a; request = r; }

        @Override public void action() {
            try {
                String[] p = request.getContent().split(",");
                int a = Integer.parseInt(p[0].trim());
                int b = Integer.parseInt(p[1].trim());
                long sum = 0;
                for (int i = a; i <= b; i++) sum += i;
                Thread.sleep(300);
                ACLMessage reply = request.createReply();
                reply.setPerformative(ACLMessage.CONFIRM);
                reply.setLanguage("sum");
                reply.setContent(String.valueOf(sum));
                agent.send(reply);
                System.out.println(agent.getLocalName() +
                        " [ComputeTask]: посчитал [" + a + ".." + b + "] = " + sum);
            } catch (Exception e) {
                ACLMessage reply = request.createReply();
                reply.setPerformative(ACLMessage.FAILURE);
                reply.setContent("Ошибка: " + e.getMessage());
                agent.send(reply);
            }
        }
    }
}