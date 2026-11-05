import jade.core.Agent;
import jade.core.Location;

public abstract class MigratingAgent extends Agent {

    protected Location destination;
    protected Object[] ownArgs;

    @Override
    protected void setup() {
        Object[] args = getArguments();

        if (args != null && args.length > 0 && args[args.length - 1] instanceof Location) {
            destination = (Location) args[args.length - 1];
            ownArgs = new Object[args.length - 1];
            System.arraycopy(args, 0, ownArgs, 0, args.length - 1);
        } else {
            destination = null;
            ownArgs = args;
        }

        if (destination != null) {
            System.out.println(getLocalName() +
                    ": начинаю в " + here().getName() +
                    ", мигрирую в " + destination.getName());
            doMove(destination);
        } else {
            System.out.println(getLocalName() +
                    ": начинаю в " + here().getName() +
                    " (без миграции)");
            onArrived();
        }
    }

    @Override
    protected void afterMove() {
        System.out.println(getLocalName() +
                ": прибыл в " + here().getName());
        onArrived();
    }

    protected abstract void onArrived();
}