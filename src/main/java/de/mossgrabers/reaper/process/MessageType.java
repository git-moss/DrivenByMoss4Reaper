// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.process;


/**
 * The messages which are exchanged with the C++ backend. Must be identical to the constants in
 * Protocol.h of the backend!
 *
 * @author Jürgen Moßgraber
 */
final class MessageType
{
    /** The version of the protocol. Increase if anything in the protocol is changed. */
    static final int PROTOCOL_VERSION                 = 1;

    /** The maximum length of a message. A larger length means that the data stream is broken. */
    static final int MAX_MESSAGE_LENGTH               = 64 * 1024 * 1024;

    /** Used in both directions, the 1st message which must be sent. */
    static final int HELLO                            = 1;
    /** Used in both directions, the answer to a request. */
    static final int RESPONSE                         = 2;

    // Backend -> Java

    static final int STARTUP                          = 10;
    static final int ADD_DEVICE                       = 11;
    static final int START_INFRASTRUCTURE             = 12;
    static final int DISPLAY_WINDOW                   = 13;
    static final int DISPLAY_PROJECT_WINDOW           = 14;
    static final int DISPLAY_PARAMETER_WINDOW         = 15;
    static final int RESTART_CONTROLLERS              = 16;
    static final int UPDATE_MODEL                     = 17;
    static final int SET_DEFAULT_DOCUMENT_SETTINGS    = 18;
    static final int GET_FORMATTED_DOCUMENT_SETTINGS  = 19;
    static final int SET_FORMATTED_DOCUMENT_SETTINGS  = 20;
    static final int MIDI_EVENT                       = 21;
    static final int SHUTDOWN                         = 22;

    // Java -> Backend

    static final int PROCESS_NO_ARG                   = 50;
    static final int PROCESS_STRING_ARG               = 51;
    static final int PROCESS_STRING_ARGS              = 52;
    static final int PROCESS_INT_ARG                  = 53;
    static final int PROCESS_DOUBLE_ARG               = 54;
    static final int ENABLE_UPDATES                   = 55;
    static final int DELAY_UPDATES                    = 56;
    static final int PROCESS_MIDI_ARG                 = 57;
    static final int GET_MIDI_INPUTS                  = 58;
    static final int GET_MIDI_OUTPUTS                 = 59;
    static final int OPEN_MIDI_INPUT                  = 60;
    static final int OPEN_MIDI_OUTPUT                 = 61;
    static final int CLOSE_MIDI_INPUT                 = 62;
    static final int CLOSE_MIDI_OUTPUT                = 63;
    static final int SEND_MIDI_DATA                   = 64;
    static final int SET_NOTE_INPUT_FILTERS           = 65;
    static final int SET_NOTE_INPUT_KEY_TABLE         = 66;
    static final int SET_NOTE_INPUT_VELOCITY_TABLE    = 67;
    static final int INFRASTRUCTURE_STARTED           = 68;


    /**
     * Private due to helper class.
     */
    private MessageType ()
    {
        // Intentionally empty
    }
}
