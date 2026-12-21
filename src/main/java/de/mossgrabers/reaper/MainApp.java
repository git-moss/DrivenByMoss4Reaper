// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper;

import de.mossgrabers.framework.controller.IControllerDefinition;
import de.mossgrabers.framework.utils.OperatingSystem;
import de.mossgrabers.framework.utils.Pair;
import de.mossgrabers.reaper.communication.BackendExchange;
import de.mossgrabers.reaper.communication.Processor;
import de.mossgrabers.reaper.controller.ControllerInstanceManager;
import de.mossgrabers.reaper.controller.IControllerInstance;
import de.mossgrabers.reaper.framework.Actions;
import de.mossgrabers.reaper.framework.IniFiles;
import de.mossgrabers.reaper.framework.configuration.DocumentSettingsUI;
import de.mossgrabers.reaper.framework.configuration.IfxSetting;
import de.mossgrabers.reaper.framework.daw.BrowserContentType;
import de.mossgrabers.reaper.framework.device.DeviceManager;
import de.mossgrabers.reaper.framework.graphics.SVGImage;
import de.mossgrabers.reaper.framework.midi.MidiAccessImpl;
import de.mossgrabers.reaper.framework.midi.MidiConnection;
import de.mossgrabers.reaper.framework.midi.ReaperMidiDevice;
import de.mossgrabers.reaper.ui.MainFrame;
import de.mossgrabers.reaper.ui.WindowManager;
import de.mossgrabers.reaper.ui.utils.LogModel;
import de.mossgrabers.reaper.ui.utils.PropertiesEx;
import de.mossgrabers.reaper.ui.utils.SafeRunLater;

import org.usb4java.LibUsb;
import org.usb4java.LibUsbException;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.SysexMessage;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Base64.Decoder;
import java.util.Base64.Encoder;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Main window which provides the user interface.
 *
 * @author Jürgen Moßgraber
 */
public abstract class MainApp implements BackendExchange, AppCallback, WindowManager
{
    private static final int                DEVICE_UPDATE_RATE = 30;
    private static final Pattern            TAG_PATTERN        = Pattern.compile ("(.*?)=\"(.*?)\"\\s*");
    /** Sent by the backend before the infrastructure is started, if the audio device is closed. */
    private static final String             AUDIO_CLOSED       = "/project/engine 0\n";

    private final LogModel                  logModel           = new LogModel ();

    private final MainConfiguration         mainConfiguration  = new MainConfiguration ();
    private final Object                    mainFrameLock      = new Object ();
    private MainFrame                       mainFrame;

    private final ControllerInstanceManager instanceManager;
    private Timer                           animationTimer     = null;
    private final String                    iniPath;
    private final IniFiles                  iniFiles           = new IniFiles ();
    private final Object                    startupLock        = new Object ();
    private volatile boolean                isAudioClosed      = false;
    private final Map<String, String>       instanceSettings   = new HashMap<> ();


    /**
     * Constructor.
     *
     * @param iniPath The Reaper path which contains all INI files
     * @param majorVersion The major application version
     * @param minorVersion The minor application version
     */
    public MainApp (final String iniPath, final int majorVersion, final int minorVersion)
    {
        this.iniPath = iniPath;

        // To not again loose any exception from executors or delayed methods...
        Thread.setDefaultUncaughtExceptionHandler ((thread, throwable) -> {
            final StringWriter writer = new StringWriter ();
            throwable.printStackTrace (new PrintWriter (writer));
            this.logModel.info (writer.toString ());
        });

        this.instanceManager = new ControllerInstanceManager (this.logModel, this, this, this.iniFiles, majorVersion, minorVersion);

        if (this.iniPath == null || this.iniPath.isEmpty ())
        {
            this.logModel.info ("Missing INI path parameter! Cannot start the application.");
            return;
        }

        this.loadConfig ();
        this.loadINIFiles (this.iniPath);
    }


    /**
     * Initialize USB.
     */
    protected void initUSB ()
    {
        try
        {
            final int result = LibUsb.init (null);
            if (result != LibUsb.SUCCESS)
                throw new LibUsbException ("Unable to initialize libusb.", result);

            // Print LibUsb errors and warnings
            LibUsb.setOption (null, LibUsb.OPTION_LOG_LEVEL, LibUsb.LOG_LEVEL_WARNING);
        }
        catch (final LibUsbException ex)
        {
            this.logModel.error ("Could not initialise LibUsb.", ex);
        }
    }


    /**
     * Exits the application.
     */
    public void exit ()
    {
        this.logModel.info ("Exiting platform...");

        this.logModel.info ("Stopping flush timer...");
        if (this.animationTimer != null)
            this.animationTimer.stop ();

        this.instanceManager.stopAll ();

        SVGImage.clearCache ();

        this.saveConfig ();

        MidiConnection.cleanupUnusedDevices ();

        this.logModel.info ("Shutting down USB...");
        // Seems to only work on Windows. Mac and Linux hang and crash...
        if (OperatingSystem.get () == OperatingSystem.WINDOWS)
            LibUsb.exit (null);
    }


    /**
     * Load the settings from the configuration file.
     */
    protected void loadConfig ()
    {
        try
        {
            this.mainConfiguration.load (this.iniPath);
        }
        catch (final IOException ex)
        {
            this.logModel.error ("Could not load main configuration.", ex);
        }

        SVGImage.clearCache ();
    }


    /**
     * Save the settings from the configuration file.
     */
    protected void saveConfig ()
    {
        if (this.iniPath == null)
        {
            this.logModel.error ("INI path is not configured?!", null);
            return;
        }

        this.logModel.info ("Storing configuration...");
        this.instanceManager.save (this.mainConfiguration);

        try
        {
            if (this.mainFrame != null)
                this.mainConfiguration.storeStagePlacement (this.mainFrame);
            this.mainConfiguration.save (this.iniPath);
        }
        catch (final IOException ex)
        {
            this.logModel.error ("Could not store configuration file.", ex);
        }
    }


    /**
     * Add an available device.
     *
     * @param name The name of the device
     * @param identifier The ID of the device (can be the DLL path)
     */
    public void addDevice (final String name, final String identifier)
    {
        // The devices are already known if the control surface gets re-created
        if (!this.isFullyInitialised ())
            DeviceManager.get ().addDeviceInfo (name, identifier);
    }


    /**
     * Start scripting engine, open OSC and MIDI ports.
     */
    public void startupInfrastructure ()
    {
        synchronized (this.startupLock)
        {
            MidiAccessImpl.init (this);

            // Prevent double startup
            if (this.animationTimer != null)
                return;

            DeviceManager.get ().applyDeviceInfo (this.iniFiles, this.logModel);

            this.animationTimer = new Timer (DEVICE_UPDATE_RATE, event -> {
                try
                {
                    this.flushToController ();
                }
                catch (final RuntimeException ex)
                {
                    this.logModel.error ("Crash in flush timer.", ex);
                }
            });

            this.initUSB ();
            this.startFlushTimer ();
            MidiAccessImpl.readDeviceMetadata ();
            this.instanceManager.load (this.mainConfiguration);
            this.startControllers ();

            // This is required for the first startup of the plugin when it gets added to Reaper!
            if (this.mainFrame != null)
                this.mainFrame.fillControllerList ();

            // Delay the project settings quite a bit still everything is up...
            SwingUtilities.invokeLater (() -> {

                final Timer timer = new Timer (2000, e -> this.processInstanceSettings ());
                timer.setRepeats (false);
                timer.start ();

            });
        }
    }


    /**
     * Start all configured controllers.
     */
    private void startControllers ()
    {
        this.instanceManager.startAll ();
        SafeRunLater.execute (this.logModel, this::sendRefreshCommand);
    }


    /**
     * Restart all configured controllers.
     */
    public void restartControllers ()
    {
        this.instanceManager.stopAll ();
        // The restarted controllers have no pinned track
        this.processIntArg (Processor.TRACK, "0/pin", -1);
        this.startControllers ();
    }


    /**
     * Send a controller flush message to the script.
     */
    void flushToController ()
    {
        this.instanceManager.flushAll ();
    }


    /**
     * Starts the controller flush loop for display updates.
     */
    private void startFlushTimer ()
    {
        if (this.animationTimer != null)
            this.animationTimer.start ();
    }


    /**
     * Closes the given socket if it is not null.
     *
     * @param socket The socket to close
     */
    public void closeSocket (final Socket socket)
    {
        if (socket == null)
            return;
        try
        {
            socket.close ();
        }
        catch (final IOException ex)
        {
            this.logModel.error ("Could not close socket.", ex);
        }
    }


    /**
     * Parse an incoming DAW message into all configured controllers.
     *
     * @param address The message address
     * @param argument The argument
     */
    private void handleReceiveOSC (final String address, final String argument)
    {
        this.instanceManager.parseAll (address, argument);
    }


    /** {@inheritDoc} */
    @Override
    public void invokeAction (final int actionID)
    {
        if (Actions.isBlocked (actionID))
            return;

        this.processIntArg ("action", "", actionID);
    }


    /** {@inheritDoc} */
    @Override
    public void processNoArg (final Processor processor, final String command)
    {
        this.processNoArg (processor.name ().toLowerCase (Locale.US), command);
    }


    /**
     * Call Reaper command in the backend.
     *
     * @param processor The processor ID
     * @param command The command ID
     */
    public abstract void processNoArg (final String processor, final String command);


    /** {@inheritDoc} */
    @Override
    public void processStringArg (final Processor processor, final String command, final String value)
    {
        this.processStringArg (processor.name ().toLowerCase (Locale.US), command, value);
    }


    /**
     * Call Reaper command in the backend.
     *
     * @param processor The processor ID
     * @param command The command ID
     * @param value A string value
     */
    public abstract void processStringArg (final String processor, final String command, final String value);


    /** {@inheritDoc} */
    @Override
    public void processStringArgs (final Processor processor, final String command, final String [] values)
    {
        this.processStringArgs (processor.name ().toLowerCase (Locale.US), command, values);
    }


    /**
     * Call Reaper command in the backend.
     *
     * @param processor The processor ID
     * @param command The command ID
     * @param values Several string values
     */
    public abstract void processStringArgs (final String processor, final String command, final String [] values);


    /** {@inheritDoc} */
    @Override
    public void processIntArg (final Processor processor, final String command, final int value)
    {
        this.processIntArg (processor.name ().toLowerCase (Locale.US), command, value);
    }


    /**
     * Call Reaper command in the backend.
     *
     * @param processor The processor ID
     * @param command The command ID
     * @param value An integer value
     */
    public abstract void processIntArg (final String processor, final String command, final int value);


    /** {@inheritDoc} */
    @Override
    public void processDoubleArg (final Processor processor, final String command, final double value)
    {
        this.processDoubleArg (processor.name ().toLowerCase (Locale.US), command, value);
    }


    /**
     * Call Reaper command in the backend.
     *
     * @param processor The processor ID
     * @param command The command ID
     * @param value A double value
     */
    public abstract void processDoubleArg (final String processor, final String command, final double value);


    /** {@inheritDoc} */
    @Override
    public void delayUpdates (final Processor processor)
    {
        this.delayUpdates (processor.name ().toLowerCase (Locale.US));
    }


    /**
     * Delay updates for a specific processor. Use to prevents that Reaper sends old values before
     * the latest ones are applied.
     *
     * @param processor The processor to delay
     */
    public abstract void delayUpdates (final String processor);


    /** {@inheritDoc} */
    @Override
    public void enableUpdates (final Processor processor, final boolean enable)
    {
        this.enableUpdates (processor.name ().toLowerCase (Locale.US), enable);
    }


    /**
     * Disable/enable an update processor for performance improvements.
     *
     * @param processor The processor to The processor to disable/enable
     * @param enable True to enable processor updates, false to disable
     */
    public abstract void enableUpdates (String processor, boolean enable);


    /** {@inheritDoc} */
    @Override
    public abstract void processMidiArg (final int deviceID, final int status, final int data1, final int data2);


    /** {@inheritDoc} */
    @Override
    public abstract Map<Integer, String> getMidiInputs ();


    /** {@inheritDoc} */
    @Override
    public abstract Map<Integer, String> getMidiOutputs ();


    /** {@inheritDoc} */
    @Override
    public IControllerInstance addController (final IControllerDefinition definition)
    {
        if (this.instanceManager.isInstantiated (definition))
        {
            this.logModel.info ("Only one instance of a controller type is supported!");
            return null;
        }

        final IControllerInstance controllerInstance = this.instanceManager.instantiate (definition);
        controllerInstance.start ();
        this.sendRefreshCommand ();
        return controllerInstance;
    }


    /** {@inheritDoc} */
    @Override
    public List<IControllerInstance> detectControllers ()
    {
        // In case a device was hot-swapped
        MidiAccessImpl.readDeviceMetadata ();

        final List<IControllerInstance> addedControllers = new ArrayList<> ();

        for (final IControllerDefinition definition: this.instanceManager.getDefinitions ())
        {
            // Already detected
            if (this.instanceManager.isInstantiated (definition))
                continue;

            for (final Pair<String [], String []> pair: definition.getMidiDiscoveryPairs (OperatingSystem.get ()))
            {
                if (this.matchPorts (pair.getKey (), pair.getValue ()))
                {
                    // Found!
                    final IControllerInstance c = this.addController (definition);
                    if (c != null)
                        addedControllers.add (c);
                }
            }
        }

        return addedControllers;
    }


    private boolean matchPorts (final String [] ins, final String [] outs)
    {
        // Ignore utility extensions, which would always match
        if (ins.length == 0 && outs.length == 0)
            return false;

        // Is there a match?
        final List<MidiDevice> inputDevices = lookupInputs (ins);
        if (ins.length != inputDevices.size ())
            return false;

        final List<MidiDevice> outputDevices = lookupOutputs (outs);
        if (outs.length != outputDevices.size ())
            return false;

        // Is one of the MIDI device already in use?
        return !this.instanceManager.areInUse (inputDevices, outputDevices);
    }


    private static List<MidiDevice> lookupOutputs (final String [] outs)
    {
        final List<MidiDevice> outputDevices = new ArrayList<> ();
        for (final String outputName: outs)
        {
            final MidiDevice outputDevice = MidiAccessImpl.getOutputDevice (outputName);
            if (outputDevice != null)
                outputDevices.add (outputDevice);
        }
        return outputDevices;
    }


    private static List<MidiDevice> lookupInputs (final String [] ins)
    {
        final List<MidiDevice> inputDevices = new ArrayList<> ();
        for (final String inputName: ins)
        {
            final MidiDevice inputDevice = MidiAccessImpl.getInputDevice (inputName);
            if (inputDevice != null)
                inputDevices.add (inputDevice);
        }
        return inputDevices;
    }


    /** {@inheritDoc} */
    @Override
    public void editController (final int controllerIndex)
    {
        this.instanceManager.edit (controllerIndex);
        this.instanceManager.getInstances ().get (controllerIndex).restart ();
        this.sendRefreshCommand ();
    }


    /** {@inheritDoc} */
    @Override
    public void removeController (final int controllerIndex)
    {
        this.instanceManager.remove (controllerIndex);
    }


    /** {@inheritDoc} */
    @Override
    public void toggleEnableController (final int controllerIndex)
    {
        final IControllerInstance controller = this.instanceManager.getInstances ().get (controllerIndex);
        controller.storeConfiguration ();
        if (controller.isEnabled ())
        {
            controller.start ();
            this.sendRefreshCommand ();
        }
        else
            controller.stop ();
    }


    /** {@inheritDoc} */
    @Override
    public void projectSettings ()
    {
        this.instanceManager.projectSettings ();
    }


    /** {@inheritDoc} */
    @Override
    public void parameterSettings (final int controllerIndex)
    {
        this.instanceManager.parameterSettings (controllerIndex);
    }


    /** {@inheritDoc} */
    @Override
    public void sendRefreshCommand ()
    {
        this.processNoArg (Processor.REFRESH);
    }


    /** {@inheritDoc} */
    @Override
    public void sendMIDIPortRefreshCommand ()
    {
        this.instanceManager.refreshMIDIAll ();
        this.restartControllers ();
        SafeRunLater.execute (this.logModel, () -> this.mainFrame.forceRedrawControllerList ());
    }


    /** {@inheritDoc} */
    @Override
    public void clearLogMessage ()
    {
        this.logModel.clearLogMessage ();
    }


    /**
     * Update the data model.
     *
     * @param data The data formatted as pseudo OSC commands, separated by line breaks
     */
    public void updateModel (final String data)
    {
        if (data == null || data.isEmpty ())
            return;

        // Do not use Swing here since this is called before the infrastructure is started.
        // Afterwards, the
        // same message is the normal update of the engine state
        if (!this.isFullyInitialised () && AUDIO_CLOSED.equals (data))
        {
            this.isAudioClosed = true;
            return;
        }

        SafeRunLater.execute (this.logModel, () -> {
            for (final String command: data.split ("\n"))
            {
                final String [] split = command.split (" ");
                final String params = split.length == 1 ? null : command.substring (split[0].length () + 1);
                try
                {
                    this.handleReceiveOSC (split[0], params);
                }
                catch (final IllegalArgumentException ex)
                {
                    final StringWriter sw = new StringWriter ();
                    ex.printStackTrace (new PrintWriter (sw));
                    this.logModel.info (sw.toString ());
                }
            }
        });
    }


    /**
     * Set the default initial settings for the document/project.
     */
    public void setDefaultDocumentSettings ()
    {
        // Remove not yet applied settings of a previously loaded project
        synchronized (this.instanceSettings)
        {
            this.instanceSettings.clear ();
        }

        for (final IControllerInstance instance: this.instanceManager.getInstances ())
            instance.getDocumentSettingsUI ().getSettings ().forEach (IfxSetting::reset);
    }


    /**
     * Get the formatted document settings formatted to be stored in the Reaper extension data
     *
     * @return The formatted document settings
     */
    public String getFormattedDocumentSettings ()
    {
        final StringBuilder data = new StringBuilder ();

        for (final IControllerInstance instance: this.instanceManager.getInstances ())
        {
            final IControllerDefinition definition = instance.getDefinition ();

            final DocumentSettingsUI documentSettingsUI = instance.getDocumentSettingsUI ();
            documentSettingsUI.store ();
            final PropertiesEx properties = documentSettingsUI.store ();
            final StringWriter writer = new StringWriter ();
            final Encoder encoder = Base64.getEncoder ();
            try
            {
                properties.store (writer, "");
                final String str = writer.toString ();
                final String encodedString = encoder.encodeToString (str.getBytes (StandardCharsets.UTF_8));
                final String tag = definition.getHardwareModel ().replace (' ', '_').replace ('/', '_').toUpperCase (Locale.US);
                data.append (tag).append ("=\"").append (encodedString).append ("\"\n");
            }
            catch (final IOException ex)
            {
                final StringWriter sw = new StringWriter ();
                ex.printStackTrace (new PrintWriter (sw));
                this.logModel.info (sw.toString ());
            }
        }

        return data.toString ();
    }


    /**
     * Set the formatted document settings which were stored in the Reaper extension data. Called
     * once for each line, which contains the settings of one controller.
     *
     * @param data The formatted document settings
     */
    public void setFormattedDocumentSettings (final String data)
    {
        final Matcher matcher = TAG_PATTERN.matcher (data);
        final Decoder decoder = Base64.getDecoder ();

        synchronized (this.instanceSettings)
        {
            while (matcher.find ())
            {
                if (matcher.groupCount () != 2)
                    break;

                final String tag = matcher.group (1);
                final String propertiesText = new String (decoder.decode (matcher.group (2)), StandardCharsets.UTF_8);
                this.instanceSettings.put (tag, propertiesText);
            }

            if (this.isFullyInitialised ())
                this.processInstanceSettings ();
        }
    }


    /**
     * Handle a MIDI message.
     *
     * @param deviceID The device (MIDI input port) which received the message
     * @param data The MIDI message
     */
    public void onMIDIMessage (final int deviceID, final byte [] data)
    {
        final MidiMessage midiMessage;
        try
        {
            final int statusInt = data[0] & 0xFF;
            if (statusInt == 0xF0)
                midiMessage = new SysexMessage (data, data.length);
            else if (data.length == 3)
                midiMessage = new ShortMessage (statusInt, data[1] & 0xFF, data[2] & 0xFF);
            else
            {
                // Ignore active sensing
                if (data.length == 1 && statusInt == 0xFE)
                    return;
                throw new InvalidMidiDataException ("Unknown MIDI data of length " + data.length);
            }
        }
        catch (final InvalidMidiDataException ex)
        {
            this.logModel.info (ex.getMessage ());
            return;
        }

        for (final ReaperMidiDevice input: MidiAccessImpl.getInputDevices ())
        {
            if (input.getDeviceID () == deviceID)
            {
                input.handleMidiMessageFromBackend (midiMessage);
                return;
            }
        }
    }


    /**
     * These need to be applied later since the instances might not be instantiated at the time the
     * settings are loaded.
     */
    private void processInstanceSettings ()
    {
        synchronized (this.instanceSettings)
        {
            if (this.instanceSettings.isEmpty ())
                return;

            for (final IControllerInstance instance: this.instanceManager.getInstances ())
            {
                final IControllerDefinition definition = instance.getDefinition ();
                final String tag = definition.getHardwareModel ().replace (' ', '_').replace ('/', '_').toUpperCase (Locale.US);

                final String propertiesText = this.instanceSettings.get (tag);
                if (propertiesText != null)
                    instance.getDocumentSettingsUI ().parse (propertiesText);
            }
            this.instanceSettings.clear ();
        }
    }


    /**
     * Load and parse all Reaper INI files, which contain information about the available devices.
     *
     * @param path The path which contains the INI files
     */
    private final void loadINIFiles (final String path)
    {
        this.logModel.info ("Loading device INI files from " + path + " ...");
        this.iniFiles.init (path, this.logModel);
    }


    /**
     * Shows the application stage and ensures that it is brought to the front of all stages.
     */
    public void showStage ()
    {
        SafeRunLater.execute (this.logModel, () -> {
            try
            {
                final MainFrame win = this.getMainFrame ();
                win.setVisible (true);
                win.toFront ();
            }
            catch (final RuntimeException ex)
            {
                final StringWriter sw = new StringWriter ();
                ex.printStackTrace (new PrintWriter (sw));
                this.logModel.info (sw.toString ());
            }
        });
    }


    /**
     * Shows the application stage and ensures that it is brought to the front of all stages. After
     * that the project settings window is displayed.
     */
    public void showProjectWindow ()
    {
        SafeRunLater.execute (this.logModel, () -> {
            try
            {
                final MainFrame win = this.getMainFrame ();
                win.setVisible (true);
                win.toFront ();
                win.projectSettings ();
            }
            catch (final RuntimeException ex)
            {
                final StringWriter sw = new StringWriter ();
                ex.printStackTrace (new PrintWriter (sw));
                this.logModel.info (sw.toString ());
            }
        });
    }


    /**
     * Shows the application stage and ensures that it is brought to the front of all stages. After
     * that the parameter mapping window is displayed.
     */
    public void showParameterWindow ()
    {
        SafeRunLater.execute (this.logModel, () -> {
            try
            {
                final MainFrame win = this.getMainFrame ();
                win.setVisible (true);
                win.toFront ();
                win.parameterMapping ();
            }
            catch (final RuntimeException ex)
            {
                final StringWriter sw = new StringWriter ();
                ex.printStackTrace (new PrintWriter (sw));
                this.logModel.info (sw.toString ());
            }
        });
    }


    /** {@inheritDoc} */
    @Override
    public MainFrame getMainFrame ()
    {
        synchronized (this.mainFrameLock)
        {
            if (this.mainFrame == null)
            {
                this.setSystemLF ();
                this.mainFrame = new MainFrame (this, this.instanceManager, this.logModel);
                this.mainConfiguration.restoreStagePlacement (this.mainFrame);
            }
            return this.mainFrame;
        }
    }


    private void setSystemLF ()
    {
        try
        {
            // Setting GTKLookAndFeel which is the system look and feel on Ubuntu crashes currently
            // fcitx (input layer) and makes Reaper unresponsible. The following error is logged in
            // the debugger console:
            // GLib-GIO-CRITICAL **: g_dbus_proxy_new: assertion 'G_IS_DBUS_CONNECTION (connection)'
            // failed
            // As a workaround the crossplatform L&F is used
            final String systemLookAndFeelClassName;
            if (OperatingSystem.get () == OperatingSystem.LINUX)
                systemLookAndFeelClassName = UIManager.getCrossPlatformLookAndFeelClassName ();
            else
                systemLookAndFeelClassName = UIManager.getSystemLookAndFeelClassName ();
            UIManager.setLookAndFeel (systemLookAndFeelClassName);
        }
        catch (final ClassNotFoundException | InstantiationException | IllegalAccessException | UnsupportedLookAndFeelException ex)
        {
            this.logModel.error ("Could not set System Look&Feel.", ex);
        }
    }


    /** {@inheritDoc} */
    @Override
    public boolean [] getBrowserColumnsVisibility (final BrowserContentType browserContentType)
    {
        final boolean [] visibilities = new boolean [8];
        final String key = "BROWSER_FILTER_COLUMN_" + browserContentType.name ();
        for (int i = 0; i < visibilities.length; i++)
            visibilities[i] = this.mainConfiguration.getBoolean (key + i, browserContentType != BrowserContentType.PRESET);
        return visibilities;
    }


    /** {@inheritDoc} */
    @Override
    public void setBrowserColumnsVisibility (final BrowserContentType browserContentType, final boolean [] visibilities)
    {
        final String key = "BROWSER_FILTER_COLUMN_" + browserContentType.name ();
        for (int i = 0; i < visibilities.length; i++)
            this.mainConfiguration.putBoolean (key + i, visibilities[i]);
    }


    /** {@inheritDoc} */
    @Override
    public boolean getPopupWindowNotification ()
    {
        return this.mainConfiguration.getBoolean ("ENABLE_POPUP_WINDOW_NOTIFICATION", true);
    }


    /** {@inheritDoc} */
    @Override
    public void setPopupWindowNotification (final boolean enabled)
    {
        this.mainConfiguration.putBoolean ("ENABLE_POPUP_WINDOW_NOTIFICATION", enabled);
    }


    /** {@inheritDoc} */
    @Override
    public boolean isFullyInitialised ()
    {
        return this.animationTimer != null;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isAudioClosed ()
    {
        return this.isAudioClosed;
    }


    /** {@inheritDoc} */
    @Override
    public abstract boolean openMidiInput (final int deviceID);


    /** {@inheritDoc} */
    @Override
    public abstract boolean openMidiOutput (final int deviceID);


    /** {@inheritDoc} */
    @Override
    public abstract void closeMidiInput (final int deviceID);


    /** {@inheritDoc} */
    @Override
    public abstract void closeMidiOutput (final int deviceID);


    /** {@inheritDoc} */
    @Override
    public abstract void sendMidiData (final int deviceID, final byte [] data);


    /** {@inheritDoc} */
    @Override
    public abstract void setNoteInputFilters (final int deviceID, final int noteInputIndex, String [] backendFilters);


    /** {@inheritDoc} */
    @Override
    public abstract void setNoteInputKeyTranslationTable (final int deviceID, final int noteInputIndex, final int [] table);


    /** {@inheritDoc} */
    @Override
    public abstract void setNoteInputVelocityTranslationTable (final int deviceID, final int noteInputIndex, final int [] table);
}
