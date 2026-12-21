// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.process;

import de.mossgrabers.reaper.MainApp;
import de.mossgrabers.reaper.process.BackendConnection.Message;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;


/**
 * The application if it runs in its own process. Sends all calls to the C++ backend as messages
 * instead of using JNI. Since all native methods are overwritten, they are never linked.
 *
 * @author Jürgen Moßgraber
 */
public class ProcessMainApp extends MainApp
{
    private final BackendConnection connection;


    /**
     * Constructor.
     *
     * @param connection The connection to the backend
     * @param iniPath The Reaper path which contains all INI files
     * @param majorVersion The major application version
     * @param minorVersion The minor application version
     */
    ProcessMainApp (final BackendConnection connection, final String iniPath, final int majorVersion, final int minorVersion)
    {
        super (iniPath, majorVersion, minorVersion);

        this.connection = connection;
    }


    /** {@inheritDoc} */
    @Override
    public void processNoArg (final String processor, final String command)
    {
        this.connection.send (MessageType.PROCESS_NO_ARG, out -> {
            BackendConnection.writeString (out, processor);
            BackendConnection.writeString (out, command);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void processStringArg (final String processor, final String command, final String value)
    {
        this.connection.send (MessageType.PROCESS_STRING_ARG, out -> {
            BackendConnection.writeString (out, processor);
            BackendConnection.writeString (out, command);
            BackendConnection.writeString (out, value);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void processStringArgs (final String processor, final String command, final String [] values)
    {
        this.connection.send (MessageType.PROCESS_STRING_ARGS, out -> {
            BackendConnection.writeString (out, processor);
            BackendConnection.writeString (out, command);
            out.writeInt (values.length);
            for (final String value: values)
                BackendConnection.writeString (out, value);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void processIntArg (final String processor, final String command, final int value)
    {
        this.connection.send (MessageType.PROCESS_INT_ARG, out -> {
            BackendConnection.writeString (out, processor);
            BackendConnection.writeString (out, command);
            out.writeInt (value);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void processDoubleArg (final String processor, final String command, final double value)
    {
        this.connection.send (MessageType.PROCESS_DOUBLE_ARG, out -> {
            BackendConnection.writeString (out, processor);
            BackendConnection.writeString (out, command);
            out.writeDouble (value);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void delayUpdates (final String processor)
    {
        this.connection.send (MessageType.DELAY_UPDATES, out -> BackendConnection.writeString (out, processor));
    }


    /** {@inheritDoc} */
    @Override
    public void enableUpdates (final String processor, final boolean enable)
    {
        this.connection.send (MessageType.ENABLE_UPDATES, out -> {
            BackendConnection.writeString (out, processor);
            out.writeBoolean (enable);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void processMidiArg (final int deviceID, final int status, final int data1, final int data2)
    {
        this.connection.send (MessageType.PROCESS_MIDI_ARG, out -> {
            out.writeInt (deviceID);
            out.writeInt (status);
            out.writeInt (data1);
            out.writeInt (data2);
        });
    }


    /** {@inheritDoc} */
    @Override
    public Map<Integer, String> getMidiInputs ()
    {
        return this.requestDevices (MessageType.GET_MIDI_INPUTS);
    }


    /** {@inheritDoc} */
    @Override
    public Map<Integer, String> getMidiOutputs ()
    {
        return this.requestDevices (MessageType.GET_MIDI_OUTPUTS);
    }


    /** {@inheritDoc} */
    @Override
    public boolean openMidiInput (final int deviceID)
    {
        return this.requestOpen (MessageType.OPEN_MIDI_INPUT, deviceID);
    }


    /** {@inheritDoc} */
    @Override
    public boolean openMidiOutput (final int deviceID)
    {
        return this.requestOpen (MessageType.OPEN_MIDI_OUTPUT, deviceID);
    }


    /** {@inheritDoc} */
    @Override
    public void closeMidiInput (final int deviceID)
    {
        this.connection.send (MessageType.CLOSE_MIDI_INPUT, out -> out.writeInt (deviceID));
    }


    /** {@inheritDoc} */
    @Override
    public void closeMidiOutput (final int deviceID)
    {
        this.connection.send (MessageType.CLOSE_MIDI_OUTPUT, out -> out.writeInt (deviceID));
    }


    /** {@inheritDoc} */
    @Override
    public void sendMidiData (final int deviceID, final byte [] data)
    {
        this.connection.send (MessageType.SEND_MIDI_DATA, out -> {
            out.writeInt (deviceID);
            BackendConnection.writeBytes (out, data);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void setNoteInputFilters (final int deviceID, final int noteInputIndex, final String [] backendFilters)
    {
        this.connection.send (MessageType.SET_NOTE_INPUT_FILTERS, out -> {
            out.writeInt (deviceID);
            out.writeInt (noteInputIndex);
            out.writeInt (backendFilters.length);
            for (final String filter: backendFilters)
                BackendConnection.writeString (out, filter);
        });
    }


    /** {@inheritDoc} */
    @Override
    public void setNoteInputKeyTranslationTable (final int deviceID, final int noteInputIndex, final int [] table)
    {
        this.sendTable (MessageType.SET_NOTE_INPUT_KEY_TABLE, deviceID, noteInputIndex, table);
    }


    /** {@inheritDoc} */
    @Override
    public void setNoteInputVelocityTranslationTable (final int deviceID, final int noteInputIndex, final int [] table)
    {
        this.sendTable (MessageType.SET_NOTE_INPUT_VELOCITY_TABLE, deviceID, noteInputIndex, table);
    }


    private void sendTable (final int type, final int deviceID, final int noteInputIndex, final int [] table)
    {
        this.connection.send (type, out -> {
            out.writeInt (deviceID);
            out.writeInt (noteInputIndex);
            out.writeInt (table.length);
            for (final int value: table)
                out.writeInt (value);
        });
    }


    private Map<Integer, String> requestDevices (final int type)
    {
        final Message response = this.connection.request (type, null);
        if (response == null)
            return Collections.emptyMap ();

        final Map<Integer, String> devices = new TreeMap<> ();
        final int count = response.data ().getInt ();
        for (int i = 0; i < count; i++)
        {
            final Integer deviceID = Integer.valueOf (response.data ().getInt ());
            devices.put (deviceID, response.readString ());
        }
        return devices;
    }


    private boolean requestOpen (final int type, final int deviceID)
    {
        final Message response = this.connection.request (type, out -> out.writeInt (deviceID));
        return response != null && response.data ().get () != 0;
    }
}
