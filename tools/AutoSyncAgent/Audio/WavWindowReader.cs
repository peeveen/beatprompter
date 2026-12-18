using System.Text;

namespace BeatPrompter.AutoSyncAgent.Audio;

/// <summary>
/// Zero-dependency RIFF/WAVE reader that seeks directly to a requested time slice [startSeconds, endSeconds]
/// and mixes all channels down to normalized mono float samples in [-1.0, 1.0].
/// Seeking directly into the <c>data</c> chunk avoids loading an entire multi-minute WAV file into memory.
/// </summary>
public static class WavWindowReader
{
	public static WavWindowSamples ReadMonoWindow(string filePath, double startSeconds, double endSeconds)
	{
		if (string.IsNullOrWhiteSpace(filePath))
			throw new InvalidOperationException("Segment has no audioFilePath.");
		if (!File.Exists(filePath))
			throw new FileNotFoundException($"Audio file not found: {filePath}", filePath);
		if (!filePath.EndsWith(".wav", StringComparison.OrdinalIgnoreCase))
			throw new NotSupportedException($"WAV inspection only supports .wav files (got '{Path.GetFileName(filePath)}').");

		using var fs = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.Read);
		using var br = new BinaryReader(fs, Encoding.ASCII, leaveOpen: false);

		// Standard RIFF/WAVE container preamble: "RIFF" + 4-byte size + "WAVE".
		if (ReadFourCc(br) != "RIFF")
			throw new InvalidDataException("Not a valid RIFF file.");
		br.ReadUInt32(); // riff chunk size
		if (ReadFourCc(br) != "WAVE")
			throw new InvalidDataException("Not a valid WAVE file.");

		ushort audioFormat = 0;
		ushort channels = 0;
		int sampleRate = 0;
		ushort bitsPerSample = 0;
		long dataOffset = -1;
		long dataSize = 0;

		// Walk RIFF sub-chunks until we have both "fmt " (encoding metadata) and "data" (raw sample payload),
		// safely skipping metadata chunks like "LIST", "JUNK", "bext", or "id3 ".
		while (fs.Position + 8 <= fs.Length)
		{
			string chunkId = ReadFourCc(br);
			uint chunkSize = br.ReadUInt32();
			long chunkStart = fs.Position;

			if (chunkId == "fmt ")
			{
				audioFormat = br.ReadUInt16();
				channels = br.ReadUInt16();
				sampleRate = br.ReadInt32();
				br.ReadInt32(); // byteRate
				br.ReadUInt16(); // blockAlign
				bitsPerSample = br.ReadUInt16();
				// WAVE_FORMAT_EXTENSIBLE (0xFFFE) stores the real sub-format GUID at offset +24 inside fmt;
				// its first 2 bytes are the standard PCM (1) or IEEE float (3) format tag.
				if (audioFormat == 0xFFFE && chunkSize >= 40)
				{
					fs.Position = chunkStart + 24;
					audioFormat = br.ReadUInt16();
				}
			}
			else if (chunkId == "data")
			{
				dataOffset = chunkStart;
				dataSize = Math.Min(chunkSize, fs.Length - chunkStart);
				break;
			}

			// RIFF chunks are word-aligned (odd chunk sizes have a trailing 1-byte pad).
			long nextPos = chunkStart + chunkSize + (chunkSize & 1);
			if (nextPos > fs.Length)
				break;
			fs.Position = nextPos;
		}

		if (dataOffset < 0 || channels == 0 || sampleRate <= 0 || bitsPerSample == 0)
			throw new InvalidDataException("Incomplete WAV header (missing fmt or data chunk).");
		if (audioFormat is not (1 or 3))
			throw new NotSupportedException($"Unsupported WAV format tag {audioFormat} (only PCM=1 and IEEE float=3 supported).");

		int bytesPerSample = bitsPerSample / 8;
		int frameBytes = channels * bytesPerSample;
		long totalFrames = dataSize / frameBytes;
		double totalDuration = (double)totalFrames / sampleRate;

		double clampedStart = Math.Clamp(startSeconds, 0.0, totalDuration);
		double clampedEnd = Math.Clamp(endSeconds, clampedStart, totalDuration);
		long startFrame = (long)Math.Floor(clampedStart * sampleRate);
		long endFrame = Math.Min(totalFrames, (long)Math.Ceiling(clampedEnd * sampleRate));
		int frameCount = (int)Math.Max(0, endFrame - startFrame);

		if (frameCount == 0)
			return new WavWindowSamples(sampleRate, clampedStart, 0.0, totalDuration, []);

		// Seek straight to the first requested sample frame and read only the requested window bytes.
		fs.Position = dataOffset + startFrame * frameBytes;
		byte[] raw = br.ReadBytes(frameCount * frameBytes);
		int actualFrames = raw.Length / frameBytes;
		var mono = new float[actualFrames];

		// Average all channels equally into mono so stereo-panned instruments (e.g. piano/guitar L/R) are preserved.
		for (int f = 0; f < actualFrames; f++)
		{
			double sum = 0.0;
			int frameOffset = f * frameBytes;
			for (int c = 0; c < channels; c++)
				sum += DecodeSample(raw, frameOffset + c * bytesPerSample, audioFormat, bitsPerSample);
			mono[f] = (float)(sum / channels);
		}

		return new WavWindowSamples(
			sampleRate,
			(double)startFrame / sampleRate,
			(double)actualFrames / sampleRate,
			totalDuration,
			mono
		);
	}

	private static string ReadFourCc(BinaryReader br) => Encoding.ASCII.GetString(br.ReadBytes(4));

	/// <summary>Decodes one little-endian PCM (8/16/24/32-bit) or 32-bit IEEE float sample into [-1.0, 1.0].</summary>
	private static double DecodeSample(byte[] buf, int offset, ushort format, ushort bits) => (format, bits) switch
	{
		(1, 8) => (buf[offset] - 128) / 128.0, // 8-bit WAV PCM is unsigned [0..255] centered at 128.
		(1, 16) => BitConverter.ToInt16(buf, offset) / 32768.0,
		(1, 24) => ((buf[offset] | (buf[offset + 1] << 8) | ((sbyte)buf[offset + 2] << 16))) / 8388608.0,
		(1, 32) => BitConverter.ToInt32(buf, offset) / 2147483648.0,
		(3, 32) => BitConverter.ToSingle(buf, offset),
		_ => throw new NotSupportedException($"Unsupported WAV format={format}, bits={bits}.")
	};
}
