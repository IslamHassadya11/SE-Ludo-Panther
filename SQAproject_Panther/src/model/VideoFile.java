package model;

import org.jcodec.api.SequenceEncoder;
import org.jcodec.common.Codec;
import org.jcodec.common.Format;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.ColorSpace;
import org.jcodec.common.model.Picture;
import org.jcodec.common.model.Rational;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Writes pictures one after the other into a video file: an MP4 file with H.264 video, which the players of Windows
 * and of a Mac show without anything installed. The pictures come as plain numbers, so this class knows nothing of
 * screens. The file has no sound.
 * <p>The work is done by the free library JCodec (pure Java, so the same JAR of the game runs it on every
 * computer). A copy of the game that was built without that library still runs: {@link #isAvailable()} says so,
 * and the game then offers no video.
 */
public final class VideoFile implements AutoCloseable {

    /** How many pictures one second of the video holds. */
    public static final int FRAMES_A_SECOND = 8;
    /** The name of a class of the library, by which its presence is checked. */
    private static final String LIBRARY = "org.jcodec.api.SequenceEncoder";

    private final Writer writer;

    /**
     * @return {@code true} if the video library is part of this copy of the game
     */
    public static boolean isAvailable() {
        try {
            Class.forName(LIBRARY, false, VideoFile.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /**
     * Starts a video file.
     *
     * @param file where to write it; a file that is there already is replaced
     * @throws IOException if the file cannot be written
     */
    public VideoFile(Path file) throws IOException {
        writer = new Writer(file);
    }

    /**
     * Adds the next picture of the video.
     *
     * @param pixels the picture row after row, one number a pixel: red, green and blue in its low 24 bits
     * @param width  the width of the picture in pixels, an even number, the same for every picture of the file
     * @param height its height in pixels, an even number, the same for every picture of the file
     * @throws IOException              if the file cannot be written
     * @throws IllegalArgumentException if the numbers do not make a picture of that size
     */
    public void add(int[] pixels, int width, int height) throws IOException {
        if (width <= 0 || height <= 0 || width % 2 != 0 || height % 2 != 0 || pixels.length != width * height) {
            throw new IllegalArgumentException("Not a picture of " + width + " x " + height);
        }
        writer.add(pixels, width, height);
    }

    /**
     * @return how many pictures the file got so far
     */
    public int frames() {
        return writer.frames;
    }

    /**
     * Finishes the file: only now can it be played.
     *
     * @throws IOException if the file cannot be written
     */
    @Override
    public void close() throws IOException {
        writer.finish();
    }

    /**
     * The part that talks to the library, kept apart so the rest of this class loads without it.
     */
    private static final class Writer {

        private final SeekableByteChannel channel;
        private final SequenceEncoder encoder;
        private Picture picture;
        private int frames;
        private boolean finished;

        Writer(Path file) throws IOException {
            channel = NIOUtils.writableChannel(file.toFile());
            encoder = new SequenceEncoder(channel, Rational.R(FRAMES_A_SECOND, 1), Format.MOV, Codec.H264, null);
        }

        void add(int[] pixels, int width, int height) throws IOException {
            if (picture == null || picture.getWidth() != width || picture.getHeight() != height) {
                picture = Picture.create(width, height, ColorSpace.RGB);
            }
            // The library keeps a color from 0 to 255 as a byte from -128 to 127.
            byte[] data = picture.getPlaneData(0);
            int at = 0;
            for (int pixel : pixels) {
                data[at++] = (byte) (((pixel >> 16) & 0xFF) - 128);
                data[at++] = (byte) (((pixel >> 8) & 0xFF) - 128);
                data[at++] = (byte) ((pixel & 0xFF) - 128);
            }
            encoder.encodeNativeFrame(picture);
            frames++;
        }

        void finish() throws IOException {
            if (finished) {
                return;
            }
            finished = true;
            try {
                encoder.finish();
            } finally {
                NIOUtils.closeQuietly(channel);
            }
        }
    }
}
