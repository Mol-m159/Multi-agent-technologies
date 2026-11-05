import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;


public class KillerAgent extends Agent {

    @Override
    protected void setup() {
        Object[] args = getArguments();
        int delay = (args != null && args.length > 0)
                ? Integer.parseInt(args[0].toString()) : 10_000;

        System.out.println(getLocalName() +
                ": kill-switch через " + delay + " мс");

        addBehaviour(new WakerBehaviour(this, delay) {
            @Override protected void onWake() {
                AID coordinator = findCoordinator();
                if (coordinator == null) {
                    System.out.println(getLocalName() +
                            ": координатор не найден — kill-switch отменён");
                    doDelete();
                    return;
                }
                ACLMessage kill = new ACLMessage(ACLMessage.REQUEST);
                kill.addReceiver(coordinator);
                kill.setLanguage(KillSwitchBehaviour.KILL_LANGUAGE);
                kill.setContent("please-resign");
                send(kill);
                System.out.println(getLocalName() +
                        ": KILL отправлен -> " + coordinator.getLocalName());
            }
        });

        addBehaviour(new CyclicBehaviour() {
            @Override public void action() {
                MessageTemplate mt = MessageTemplate.or(
                        MessageTemplate.MatchPerformative(ACLMessage.INFORM),
                        MessageTemplate.MatchPerformative(ACLMessage.FAILURE));
                ACLMessage msg = receive(mt);
                if (msg == null) { block(); return; }
                System.out.println(getLocalName() +
                        ": ответ на KILL — " +
                        ACLMessage.getPerformative(msg.getPerformative()) +
                        " ('" + msg.getContent() + "')");
                doDelete();
            }
        });
    }

    private AID findCoordinator() {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(CoordinatorAgent.COORDINATOR_SERVICE_TYPE);
        template.addServices(sd);
        try {
            DFAgentDescription[] found = DFService.search(this, template);
            if (found.length > 0) return found[0].getName();
        } catch (FIPAException e) { e.printStackTrace(); }
        return null;
    }
}