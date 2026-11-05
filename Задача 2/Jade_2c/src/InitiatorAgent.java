import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.OneShotBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class InitiatorAgent extends Agent {

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args == null || args.length < 2) {
            System.err.println("InitiatorAgent: нужны аргументы <start> <target>");
            doDelete();
            return;
        }
        final String start  = args[0].toString();
        final String target = args[1].toString();

        addBehaviour(new OneShotBehaviour(this) {
            @Override
            public void action() {
                System.out.println("[initiator] ищу маршрут " + start + " -> " + target);

                ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                req.addReceiver(new AID(start, AID.ISLOCALNAME));
                req.setContent(target);
                req.setConversationId("route-" + System.currentTimeMillis());
                req.addUserDefinedParameter("visited", "");
                send(req);

                MessageTemplate mt = MessageTemplate.and(
                        MessageTemplate.MatchConversationId(req.getConversationId()),
                        MessageTemplate.or(
                                MessageTemplate.MatchPerformative(ACLMessage.CONFIRM),
                                MessageTemplate.MatchPerformative(ACLMessage.DISCONFIRM)));

                ACLMessage resp = blockingReceive(mt, 15000);

                if (resp == null) {
                    System.out.println("[initiator] таймаут — ответ не получен");
                } else if (resp.getPerformative() == ACLMessage.CONFIRM) {
                    System.out.println("[initiator] CONFIRM. Маршрут:");
                    System.out.println(resp.getContent());
                } else {
                    System.out.println("[initiator] DISCONFIRM — узел не найден");
                }

                doDelete();
            }
        });
    }
}