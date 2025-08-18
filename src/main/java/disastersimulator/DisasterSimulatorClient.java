package disastersimulator;

import disastersimulator.client.ui.CardSelectionOverlay;
import net.fabricmc.api.ClientModInitializer;

public class DisasterSimulatorClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CardSelectionOverlay.initClient();
    }
}
