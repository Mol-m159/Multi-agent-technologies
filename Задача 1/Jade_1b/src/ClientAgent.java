import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class ClientAgent extends Agent {
    @Override
    protected void setup() {
        Object[] args = getArguments();
        String coordName = args[0].toString();
        int a = Integer.parseInt(args[1].toString());
        int b = Integer.parseInt(args[2].toString());

        ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
        req.addReceiver(new AID(coordName, AID.ISLOCALNAME));
        req.setLanguage("sum");
        req.setConversationId("test-" + System.currentTimeMillis());
        req.setContent(a + "," + b);
        send(req);

        System.out.println("Клиент: запросил сумму [" + a + ".." + b + "]");

        addBehaviour(new CyclicBehaviour() {
            @Override
            public void action() {
                MessageTemplate mt = MessageTemplate.MatchPerformative(ACLMessage.CONFIRM);
                ACLMessage msg = receive(mt);
                if (msg == null) { block(); return; }
                System.out.println("Клиент: получил сумму = " + msg.getContent());
                doDelete();
            }
        });
    }
}
