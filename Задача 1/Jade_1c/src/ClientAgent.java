import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class ClientAgent extends Agent {
    @Override
    protected void setup() {
        Object[] args = getArguments();
        String target = args[0].toString();
        int a1 = Integer.parseInt(args[1].toString());
        int b1 = Integer.parseInt(args[2].toString());
        int a2 = Integer.parseInt(args[3].toString());
        int b2 = Integer.parseInt(args[4].toString());

        AID recv = new AID(target, AID.ISLOCALNAME);

        ACLMessage r1 = new ACLMessage(ACLMessage.REQUEST);
        r1.addReceiver(recv);
        r1.setLanguage("sum");
        r1.setConversationId("req-1");
        r1.setContent(a1 + "," + b1);
        send(r1);
        System.out.println(getLocalName() + ": отправил REQUEST #1 [" + a1 + ".." + b1 + "]");

        ACLMessage r2 = new ACLMessage(ACLMessage.REQUEST);
        r2.addReceiver(recv);
        r2.setLanguage("sum");
        r2.setConversationId("req-2");
        r2.setContent(a2 + "," + b2);
        send(r2);
        System.out.println(getLocalName() + ": отправил REQUEST #2 [" + a2 + ".." + b2 +
                "] (ожидаем REFUSE, если адресат в COMPUTING)");

        addBehaviour(new CyclicBehaviour() {
            int got = 0;
            @Override
            public void action() {
                MessageTemplate mt = MessageTemplate.or(
                        MessageTemplate.MatchPerformative(ACLMessage.CONFIRM),
                        MessageTemplate.or(
                                MessageTemplate.MatchPerformative(ACLMessage.REFUSE),
                                MessageTemplate.MatchPerformative(ACLMessage.FAILURE)));
                ACLMessage msg = receive(mt);
                if (msg == null) { block(); return; }

                String perf = ACLMessage.getPerformative(msg.getPerformative());
                System.out.println(getLocalName() + ": получил " + perf +
                        " (conv=" + msg.getConversationId() +
                        ", content='" + msg.getContent() + "')");
                got++;
                if (got >= 2) doDelete();
            }
        });
    }
}
