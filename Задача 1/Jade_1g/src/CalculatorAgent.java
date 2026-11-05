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

        addBehaviour(new ElectionBehaviour(this));
    }

    @Override
    protected void takeDown() {
        try { tbf.interrupt(); } catch (Exception ignored) { }
        try { DFService.deregister(this); }
        catch (FIPAException e) { e.printStackTrace(); }
        System.out.println(getLocalName() + ": остановлен");
    }

    ThreadedBehaviourFactory getThreadedBehaviourFactory() { return tbf; }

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
            DFService.modify(this, dfd);   // ← не register, а modify
            System.out.println(getLocalName() +
                    ": DF-описание обновлено — добавлен сервис " +
                    CoordinatorAgent.COORDINATOR_SERVICE_TYPE);
        } catch (FIPAException e) {
            e.printStackTrace();
            return;
        }

        CoordinatorAgent.startCoordinatorLogic(this);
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

            // одноразовое поведение в отдельном потоке (из 1г)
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