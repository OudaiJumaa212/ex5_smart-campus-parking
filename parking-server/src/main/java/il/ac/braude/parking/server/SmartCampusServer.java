package il.ac.braude.parking.server;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import il.ac.braude.parking.common.MessageType;
import il.ac.braude.parking.common.ParkingSpotDTO;
import il.ac.braude.parking.common.ReleaseSpotRequest;
import il.ac.braude.parking.common.ReserveSpotRequest;
import ocsf.server.ConnectionToClient;

import java.util.List;
import java.util.Optional;

/**
 * Smart Campus Parking Server built on top of the standalone braude-ocsf-plus framework.
 * Notice: ZERO socket boilerplate, ZERO switch-case monolith, ZERO manual disconnect maps!
 */
public class SmartCampusServer extends EnhancedServer {

    public static final int DEFAULT_PORT = 5555;

    private final ParkingSpotRepository repository;

    public SmartCampusServer(int port, ParkingSpotRepository repository) {
        super(port);
        this.repository = repository;
        registerHandlers();
    }

    private void registerHandlers() {

        // Working reference example
        registerHandler(MessageType.SUBSCRIBE_ZONE, this::handleSubscribeZone);

        // TODO 1 & TODO 2
        registerHandler(MessageType.RESERVE_SPOT, this::handleReserveSpot);
        registerHandler(MessageType.RELEASE_SPOT, this::handleReleaseSpot);
    }

    /**
     * Reference example:
     * 1. Extracts zone name safely from MessageEnvelope.
     * 2. Adds client to the zone group via braude-ocsf-plus ClientSessionManager.
     * 3. Fetches spots from MySQL and wraps them in a Serializable ArrayList.
     */
    private MessageEnvelope handleSubscribeZone(
            MessageEnvelope request,
            ConnectionToClient client) throws Exception {

        String zoneName = request.payloadAs(String.class);

        getSessionManager().joinGroup(zoneName, client);

        List<ParkingSpotDTO> spots = repository.findByZone(zoneName);

        return MessageEnvelope.ok(
                request,
                MessageEnvelope.serializableList(spots)
        );
    }

    /**
     * TODO 1:
     * Implement RESERVE_SPOT handler.
     *
     * Steps:
     * 1. Extract ReserveSpotRequest.
     * 2. Call repository.reserveSpot(...).
     * 3. If Optional is empty -> CONFLICT.
     * 4. If present -> OK.
     */
    private MessageEnvelope handleReserveSpot(
            MessageEnvelope request,
            ConnectionToClient client) throws Exception {

        ReserveSpotRequest req =
                request.payloadAs(ReserveSpotRequest.class);

        Optional<ParkingSpotDTO> updated =
                repository.reserveSpot(
                        req.spotId(),
                        req.studentId(),
                        req.expectedVersion()
                );

        if (updated.isEmpty()) {
            return MessageEnvelope.conflict(
                    request,
                    "Spot already reserved or version mismatch"
            );
        }

        // TODO 3a: Send live update to all clients subscribed to this zone
        getSessionManager().sendToGroup(
                updated.get().zoneName(),
                MessageEnvelope.push(
                        MessageType.SPOT_UPDATED,
                        updated.get()
                )
        );

        return MessageEnvelope.ok(
                request,
                updated.get()
        );
    }

    /**
     * TODO 2:
     * Implement RELEASE_SPOT handler.
     *
     * Steps:
     * 1. Extract ReleaseSpotRequest.
     * 2. Call repository.releaseSpot(...).
     * 3. If Optional is empty -> NOT_FOUND.
     * 4. If present -> OK.
     */
    private MessageEnvelope handleReleaseSpot(
            MessageEnvelope request,
            ConnectionToClient client) throws Exception {

        ReleaseSpotRequest req =
                request.payloadAs(ReleaseSpotRequest.class);

        Optional<ParkingSpotDTO> updated =
                repository.releaseSpot(
                        req.spotId(),
                        req.studentId()
                );

        if (updated.isEmpty()) {
            return MessageEnvelope.notFound(
                    request,
                    "Spot not reserved by " + req.studentId()
            );
        }

        // TODO 3a: Send live update to all clients subscribed to this zone
        getSessionManager().sendToGroup(
                updated.get().zoneName(),
                MessageEnvelope.push(
                        MessageType.SPOT_UPDATED,
                        updated.get()
                )
        );

        return MessageEnvelope.ok(
                request,
                updated.get()
        );
    }

    @Override
    protected void serverStarted() {
        System.out.println(
                "[SERVER] SmartCampusServer is listening on port "
                        + getPort()
        );
    }

    @Override
    protected void serverStopped() {
        System.out.println(
                "[SERVER] SmartCampusServer stopped listening."
        );
    }

    public static void main(String[] args) {

        int port = args.length > 0
                ? Integer.parseInt(args[0])
                : DEFAULT_PORT;

        ParkingSpotRepository repo =
                new JdbcParkingSpotRepository();

        try {

            int count =
                    repo.findByZone("ZONE_A").size();

            System.out.println(
                    "[DB] Connected to MySQL successfully "
                            + "(ZONE_A spots loaded: "
                            + count + ")"
            );

        } catch (Exception ex) {

            System.err.println(
                    "[DB] ERROR: Could not connect to MySQL ("
                            + DatabaseConfig.getUrl()
                            + ")"
            );

            System.err.println(
                    "[DB] Check that MySQL is running, "
                            + "sql/schema.sql was executed, "
                            + "and DatabaseConfig password is correct."
            );

            System.err.println(
                    "[DB] Details: "
                            + ex.getMessage()
            );

            return;
        }

        SmartCampusServer server =
                new SmartCampusServer(port, repo);

        Runtime.getRuntime().addShutdownHook(
                new Thread(() -> {
                    try {
                        server.close();
                    } catch (Exception ignored) {
                    }
                })
        );

        try {

            server.listen();

        } catch (Exception ex) {

            System.err.println(
                    "[SERVER] Failed to start on port "
                            + port
                            + ": "
                            + ex.getMessage()
            );

            System.err.println(
                    "[SERVER] Tip: If port is already in use, "
                            + "click Stop (Terminate) on any "
                            + "previous server run!"
            );
        }
    }
}