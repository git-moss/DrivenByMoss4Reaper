// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.process;

import de.mossgrabers.reaper.process.BackendConnection.Message;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Starts the application in its own process. It is started from the C++ backend and receives
 * messages from it via the standard input. The standard output is not used for the other direction
 * since the Java Virtual Machine and native libraries might print something to it.
 *
 * @author Jürgen Moßgraber
 */
public class ProcessMain
{
    private static final String     PIPE_PREFIX     = "\\\\.\\pipe\\";
    private static final Pattern    VERSION_PATTERN = Pattern.compile ("(\\d+)\\.(\\d+)");

    private final BackendConnection connection;
    private ProcessMainApp          app;


    /**
     * The main method.
     *
     * @param args On Windows the last argument is the name of the pipe to which the messages to the
     *            backend must be sent. On MacOS and Linux the standard input is a socket which can
     *            be used in both directions
     * @throws IOException Could not open the connection to the backend
     */
    public static void main (final String [] args) throws IOException
    {
        final boolean isPipe = args.length > 0 && args[args.length - 1].startsWith (PIPE_PREFIX);
        final InputStream in = new FileInputStream (FileDescriptor.in);
        final FileOutputStream out = isPipe ? new FileOutputStream (args[args.length - 1]) : new FileOutputStream (FileDescriptor.in);

        // Nobody else is allowed to use the connection. The error stream is written to the log file
        System.setIn (InputStream.nullInputStream ());
        System.setOut (System.err);

        new ProcessMain (new BackendConnection (in, out)).run ();
    }


    /**
     * Constructor.
     *
     * @param connection The connection to the backend
     */
    ProcessMain (final BackendConnection connection)
    {
        this.connection = connection;
    }


    /**
     * Receive and handle all messages till the connection is closed.
     */
    void run ()
    {
        this.connection.send (MessageType.HELLO, out -> {
            out.writeInt (MessageType.PROTOCOL_VERSION);
            BackendConnection.writeString (out, System.getProperty ("java.version"));
        });

        // All messages need to be executed one after the other but not on this thread since it must
        // be
        // able to receive the answers to the requests which are sent during the execution
        final ExecutorService executor = Executors.newSingleThreadExecutor (runnable -> new Thread (runnable, "Backend messages"));

        try
        {
            while (true)
            {
                final Message message = this.connection.read ();
                executor.execute (() -> this.handleSafe (message));
            }
        }
        catch (final IOException ex)
        {
            // Closing the connection is the signal to end the process. This happens as well if
            // Reaper
            // crashed. Do not use exit since nothing must be able to prevent or delay it
            System.err.println ("Connection to Reaper closed: " + ex);
            Runtime.getRuntime ().halt (0);
        }
    }


    private void handleSafe (final Message message)
    {
        try
        {
            this.handle (message);
        }
        catch (final RuntimeException | LinkageError ex)
        {
            System.err.println ("Could not execute message " + message.type () + ":");
            ex.printStackTrace ();
        }
    }


    private void handle (final Message message)
    {
        switch (message.type ())
        {
            case MessageType.HELLO:
                final int version = message.data ().getInt ();
                if (version != MessageType.PROTOCOL_VERSION)
                {
                    System.err.println ("Protocol version of the extension is " + version + " but needs to be " + MessageType.PROTOCOL_VERSION);
                    Runtime.getRuntime ().halt (2);
                }
                return;

            case MessageType.STARTUP:
                this.startup (message.readString (), message.readString ());
                return;

            default:
                break;
        }

        if (this.app == null)
        {
            System.err.println ("Message " + message.type () + " ignored, the application is not started.");
            if (message.request () != 0)
                this.connection.respond (message, message.type () == MessageType.GET_FORMATTED_DOCUMENT_SETTINGS ? out -> BackendConnection.writeString (out, "") : null);
            return;
        }

        switch (message.type ())
        {
            case MessageType.ADD_DEVICE:
                this.app.addDevice (message.readString (), message.readString ());
                break;

            case MessageType.START_INFRASTRUCTURE:
                try
                {
                    this.app.startupInfrastructure ();
                }
                finally
                {
                    this.connection.send (MessageType.INFRASTRUCTURE_STARTED);
                }
                break;

            case MessageType.DISPLAY_WINDOW:
                requestForeground ();
                this.app.showStage ();
                break;

            case MessageType.DISPLAY_PROJECT_WINDOW:
                requestForeground ();
                this.app.showProjectWindow ();
                break;

            case MessageType.DISPLAY_PARAMETER_WINDOW:
                requestForeground ();
                this.app.showParameterWindow ();
                break;

            case MessageType.RESTART_CONTROLLERS:
                this.app.restartControllers ();
                break;

            case MessageType.UPDATE_MODEL:
                this.app.updateModel (message.readString ());
                break;

            case MessageType.SET_DEFAULT_DOCUMENT_SETTINGS:
                this.app.setDefaultDocumentSettings ();
                break;

            case MessageType.GET_FORMATTED_DOCUMENT_SETTINGS:
                String settings = "";
                try
                {
                    settings = this.app.getFormattedDocumentSettings ();
                }
                finally
                {
                    final String result = settings;
                    this.connection.respond (message, out -> BackendConnection.writeString (out, result));
                }
                break;

            case MessageType.SET_FORMATTED_DOCUMENT_SETTINGS:
                this.app.setFormattedDocumentSettings (message.readString ());
                break;

            case MessageType.MIDI_EVENT:
                this.app.onMIDIMessage (message.data ().getInt (), message.readBytes ());
                break;

            case MessageType.SHUTDOWN:
                try
                {
                    this.app.exit ();
                }
                finally
                {
                    // The backend waits for this and closes the connection afterwards
                    this.connection.respond (message, null);
                }
                break;

            default:
                System.err.println ("Unknown message: " + message.type ());
                break;
        }
    }


    private void startup (final String iniPath, final String appVersion)
    {
        final Matcher m = VERSION_PATTERN.matcher (appVersion);
        int majorVersion = 1;
        int minorVersion = 0;
        if (m.find ())
        {
            majorVersion = Integer.parseInt (m.group (1));
            minorVersion = Integer.parseInt (m.group (2));
        }
        this.app = new ProcessMainApp (this.connection, iniPath, majorVersion, minorVersion);
    }


    /**
     * On MacOS a process must ask to become the active application, otherwise the window is
     * displayed behind the windows of Reaper.
     */
    private static void requestForeground ()
    {
        if (GraphicsEnvironment.isHeadless () || !Desktop.isDesktopSupported ())
            return;
        final Desktop desktop = Desktop.getDesktop ();
        if (desktop.isSupported (Desktop.Action.APP_REQUEST_FOREGROUND))
            desktop.requestForeground (true);
    }
}
