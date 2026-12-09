package dev.lapidary.session;

/** Who controls a seat, from the point of view of the machine running the session. */
public enum SeatKind {
    /** A person using this machine. */
    LOCAL_HUMAN,
    /** A computer player run by the hosting machine. */
    AI,
    /** A person playing on another machine on the network. */
    REMOTE
}
