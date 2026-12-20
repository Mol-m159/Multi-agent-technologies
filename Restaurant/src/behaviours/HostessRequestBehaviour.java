package behaviours;

import agents.HostessAgent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class HostessRequestBehaviour extends CyclicBehaviour {

    private static final long serialVersionUID = 1L;

    private final HostessAgent hostess;

    public HostessRequestBehaviour(HostessAgent hostess) {
        super(hostess);
        this.hostess = hostess;
    }

    @Override
    public void action() {
        MessageTemplate reserveTemplate = MessageTemplate.and(
                MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                MessageTemplate.MatchConversationId("RESERVE_TABLE"));

        ACLMessage reserveMsg = hostess.receive(reserveTemplate);
        if (reserveMsg != null) {
            handleReserve(reserveMsg);
            return;
        }

        MessageTemplate anyRequest = MessageTemplate.MatchPerformative(ACLMessage.REQUEST);
        ACLMessage msg = hostess.receive(anyRequest);
        if (msg != null) {
            String conv = msg.getConversationId();
            if (conv != null && conv.startsWith("TABLE_CLEANED:")) {
                handleTableCleaned(msg);
            } else {
                ACLMessage refuse = msg.createReply();
                refuse.setPerformative(ACLMessage.REFUSE);
                refuse.setContent("неизвестный запрос: " + conv);
                hostess.send(refuse);
                hostess.getLogger().warning(hostess.getLocalName() +
                        ": неизвестный REQUEST с conversationId=" + conv);
            }
        } else {
            block();
        }
    }


    // RESERVE_TABLE: клиент просит столик
    private void handleReserve(ACLMessage request) {
        hostess.getLogger().info(hostess.getLocalName() +
                ": запрос столика от " + request.getSender().getLocalName() +
                ", content=" + request.getContent());

        ACLMessage reply = request.createReply();
        reply.setConversationId("RESERVE_TABLE");

        int table = hostess.reserveTable();
        if (table > 0) {
            reply.setPerformative(ACLMessage.CONFIRM);
            reply.setContent(String.valueOf(table));
        } else {
            reply.setPerformative(ACLMessage.REFUSE);
            reply.setContent("нет свободных столиков");
        }
        hostess.send(reply);
    }


    // TABLE_CLEANED:<n>: официант сообщил, что столик убран
    private void handleTableCleaned(ACLMessage request) {
        String conv = request.getConversationId();
        int tableNumber;
        try {
            tableNumber = Integer.parseInt(conv.substring("TABLE_CLEANED:".length()).trim());
        } catch (NumberFormatException e) {
            hostess.getLogger().warning(hostess.getLocalName() +
                    ": некорректный conversationId уборки: " + conv);
            ACLMessage refuse = request.createReply();
            refuse.setPerformative(ACLMessage.REFUSE);
            refuse.setContent("некорректный номер столика");
            hostess.send(refuse);
            return;
        }

        boolean released = hostess.releaseTable(tableNumber);

        ACLMessage reply = request.createReply();
        reply.setConversationId(conv);
        reply.setPerformative(ACLMessage.INFORM);
        reply.setContent(released ? "OK" : "NOT_OCCUPIED");
        hostess.send(reply);
    }
}
