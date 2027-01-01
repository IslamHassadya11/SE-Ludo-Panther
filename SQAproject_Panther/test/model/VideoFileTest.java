package model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The video file a recording is saved as.
 */
class VideoFileTest {

    /**
     * Pictures added to a video file are counted, and closing the file leaves an MP4 file on the disk: it is not
     * empty and it names its kind (ftyp) at its start, as every MP4 file does.
     */
    @Test
    void picturesBecomeAnMp4File() throws IOException {
        assertTrue(VideoFile.isAvailable(), "the video library is on the class path");
        Path file = Files.createTempFile("panther-video", ".mp4");
        file.toFile().deleteOnExit();
        int width = 64;
        int height = 48;
        VideoFile video = new VideoFile(file);
        for (int picture = 0; picture < VideoFile.FRAMES_A_SECOND; picture++) {
            int[] pixels = new int[width * height];
            java.util.Arrays.fill(pixels, picture * 30 << 16 | 0x40 << 8 | 0x90);
            video.add(pixels, width, height);
        }
        int added = video.frames();
        video.close();
        byte[] start = Files.readAllBytes(file);
        assertAll(
                () -> assertEquals(VideoFile.FRAMES_A_SECOND, added),
                () -> assertTrue(start.length > 200, "the file has the pictures in it: " + start.length),
                () -> assertEquals("ftyp", new String(start, 4, 4, java.nio.charset.StandardCharsets.US_ASCII)));
    }
}
