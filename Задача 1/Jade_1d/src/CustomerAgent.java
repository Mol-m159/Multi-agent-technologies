import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.Arrays;
import java.util.Random;

public class CustomerAgent extends Agent {

    private final Random rnd = new Random();

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args == null || args.length < 4) {
            System.err.println("CustomerAgent: нужны аргументы (coordsCsv,count,minA,maxB)");
            doDelete();
            return;
        }
        String[] coordNames = args[0].toString().split(",");
        int count = Integer.parseInt(args[1].toString());
        int minA = Integer.parseInt(args[2].toString());
        int maxB = Integer.parseInt(args[3].toString());

        System.out.println(getLocalName() + ": стартует. Координаторы=" +
                Arrays.toString(coordNames) + ", запросов=" + count);

        final int[] remaining = { count };

        addBehaviour(new WakerBehaviour(this, 1500) {
            @Override
            protected void onWake() {
                for (int i = 0; i < count; i++) {
                    int a = minA + rnd.nextInt(Math.max(1, maxB - minA));
                    int b = a + rnd.nextInt(Math.max(1, maxB - a));

                    String coord = coordNames[rnd.nextInt(coordNames.length)];

                    ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                    req.addReceiver(new AID(coord, AID.ISLOCALNAME));
                    req.setLanguage("sum");
                    req.setConversationId(getLocalName() + "-req-" + i);
                    req.setContent(a + "," + b);
                    send(req);

                    System.out.println(getLocalName() + ": REQUEST #" + i +
                            " [" + a + ".." + b + "] -> " + coord +
                            " (conv=" + req.getConversationId() + ")");
                }
            }
        });

        addBehaviour(new CyclicBehaviour() {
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
                System.out.println(getLocalName() + ": получен " + perf +
                        " (conv=" + msg.getConversationId() +
                        ", content='" + msg.getContent() + "')");
                remaining[0]--;
                if (remaining[0] <= 0) {
                    System.out.println(getLocalName() + ": все ответы получены.");
                    doDelete();
                }
            }
        });
    }
}