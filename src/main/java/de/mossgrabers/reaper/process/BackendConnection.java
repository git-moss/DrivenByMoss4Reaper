// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.process;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;


/**
 * The connection to the C++ backend which runs in the Reaper process. All numbers are big-endian. A
 * message consists of:
 * <ul>
 * <li>4 bytes: the number of the following bytes</li>
 * <li>1 byte: the type of the message</li>
 * <li>4 bytes: the number of the request, 0 if no answer is expected</li>
 * <li>the data of the message</li>
 * </ul>
 *
 * @author Jürgen Moßgraber
 */
class BackendConnection
{
    /**
     * Creates the data of a message.
     */
    @FunctionalInterface
    interface IDataWriter
    {
        /**
         * Write the data of the message.
         *
         * @param out Where to write the data to
         * @throws IOException Could not write the data
         */
        void write (DataOutputStream out) throws IOException;
    }


    /**
     * A received message.
     *
     * @param type The type of the message
     * @param request The number of the request or 0 if no answer is expected
     * @param data The data of the message
     */
    record Message (int type, int request, ByteBuffer data)
    {
        /**
         * Read the next string from the data.
         *
         * @return The string
         */
        String readString ()
        {
            return new String (this.readBytes (), StandardCharsets.UTF_8);
        }


        /**
         * Read the next byte array from the data.
         *
         * @return The bytes
         */
        byte [] readBytes ()
        {
            final byte [] bytes = new byte [this.data.getInt ()];
            this.data.get (bytes);
            return bytes;
        }
    }


    private static final int                                   HEADER_LENGTH   = 5;
    private static final int                                   REQUEST_TIMEOUT = 5;

    private final DataInputStream                              in;
    private final OutputStream                                 out;
    private final Object                                       writeLock       = new Object ();
    private final AtomicInteger                                requestCounter  = new AtomicInteger ();
    private final Map<Integer, CompletableFuture<Message>>     openRequests    = new ConcurrentHashMap<> ();


    /**
     * Constructor.
     *
     * @param in The stream to receive messages from the backend
     * @param out The stream to send messages to the backend
     */
    BackendConnection (final InputStream in, final OutputStream out)
    {
        this.in = new DataInputStream (new BufferedInputStream (in, 65536));
        this.out = out;
    }


    /**
     * Read the next message. Blocks till a message is available. Responses are directly handed to the
     * waiting thread and are not returned. Must only be called from one thread which must never wait
     * for a request!
     *
     * @return The message
     * @throws IOException The connection is closed or broken
     */
    Message read () throws IOException
    {
        while (true)
        {
            final int length = this.in.readInt ();
            if (length < HEADER_LENGTH || length > MessageType.MAX_MESSAGE_LENGTH)
                throw new IOException ("Broken message with length: " + length);

            final int type = this.in.readUnsignedByte ();
            final int request = this.in.readInt ();
            final byte [] data = new byte [length - HEADER_LENGTH];
            this.in.readFully (data);
            final Message message = new Message (type, request, ByteBuffer.wrap (data));
            if (type != MessageType.RESPONSE)
                return message;

            final CompletableFuture<Message> future = this.openRequests.remove (Integer.valueOf (request));
            if (future != null)
                future.complete (message);
        }
    }


    /**
     * Send a message without data.
     *
     * @param type The type of the message
     */
    void send (final int type)
    {
        this.send (type, 0, null);
    }


    /**
     * Send a message. Can be called from all threads.
     *
     * @param type The type of the message
     * @param dataWriter Writes the data of the message
     */
    void send (final int type, final IDataWriter dataWriter)
    {
        this.send (type, 0, dataWriter);
    }


    /**
     * Answer a request.
     *
     * @param message The message which contains the request
     * @param dataWriter Writes the data of the message, might be null
     */
    void respond (final Message message, final IDataWriter dataWriter)
    {
        this.send (MessageType.RESPONSE, message.request (), dataWriter);
    }


    /**
     * Send a request and wait for the answer.
     *
     * @param type The type of the message
     * @param dataWriter Writes the data of the message, might be null
     * @return The answer or null if there was no answer in time
     */
    Message request (final int type, final IDataWriter dataWriter)
    {
        final Integer request = Integer.valueOf (this.requestCounter.incrementAndGet ());
        final CompletableFuture<Message> future = new CompletableFuture<> ();
        this.openRequests.put (request, future);
        this.send (type, request.intValue (), dataWriter);
        try
        {
            return future.get (REQUEST_TIMEOUT, TimeUnit.SECONDS);
        }
        catch (final InterruptedException ex)
        {
            Thread.currentThread ().interrupt ();
        }
        catch (final ExecutionException | TimeoutException ex)
        {
            System.err.println ("No answer from Reaper for request " + type + ".");
        }
        this.openRequests.remove (request);
        return null;
    }


    private void send (final int type, final int request, final IDataWriter dataWriter)
    {
        try
        {
            // Write the whole message with 1 call
            final ByteArrayOutputStream buffer = new ByteArrayOutputStream (128);
            final DataOutputStream data = new DataOutputStream (buffer);
            data.writeInt (0);
            data.writeByte (type);
            data.writeInt (request);
            if (dataWriter != null)
                dataWriter.write (data);
            final byte [] bytes = buffer.toByteArray ();
            ByteBuffer.wrap (bytes).putInt (bytes.length - 4);

            synchronized (this.writeLock)
            {
                this.out.write (bytes);
                this.out.flush ();
            }
        }
        catch (final IOException ex)
        {
            // Reaper is gone, the reading thread recognizes this as well and ends the process
        }
    }


    /**
     * Write a string.
     *
     * @param out Where to write the string to
     * @param text The text to write, null is written as an empty string
     * @throws IOException Could not write
     */
    static void writeString (final DataOutputStream out, final String text) throws IOException
    {
        writeBytes (out, text == null ? new byte [0] : text.getBytes (StandardCharsets.UTF_8));
    }


    /**
     * Write a byte array.
     *
     * @param out Where to write the bytes to
     * @param bytes The bytes to write
     * @throws IOException Could not write
     */
    static void writeBytes (final DataOutputStream out, final byte [] bytes) throws IOException
    {
        out.writeInt (bytes.length);
        out.write (bytes);
    }
}
