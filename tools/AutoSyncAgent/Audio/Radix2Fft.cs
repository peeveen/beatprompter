namespace BeatPrompter.AutoSyncAgent.Audio;

/// <summary>
/// Iterative in-place Cooley-Tukey radix-2 Fast Fourier Transform (FFT) for power-of-two sizes <c>N</c>.
/// Precomputes bit-reversal indices and twiddle factors (<c>cos/sin</c>) once per window analysis so
/// transforming thousands of 10ms STFT frames runs in a few milliseconds with zero heap allocations.
/// </summary>
public sealed class Radix2Fft
{
	private readonly int _n;
	private readonly int[] _bitRev;
	private readonly double[] _cos;
	private readonly double[] _sin;

	/// <param name="n">FFT length (must be a power of 2, e.g. 1024).</param>
	public Radix2Fft(int n)
	{
		_n = n;
		_bitRev = new int[n];
		int bits = 0;
		while ((1 << bits) < n)
			bits++;

		// Bit-reversal permutation table: reorders input indices before the bottom-up butterfly stages.
		for (int i = 0; i < n; i++)
		{
			int rev = 0;
			for (int b = 0; b < bits; b++)
				if (((i >> b) & 1) != 0)
					rev |= 1 << (bits - 1 - b);
			_bitRev[i] = rev;
		}

		// Twiddle factors W_N^k = e^(-2*pi*i*k/N) = cos(angle) + i*sin(angle) for k = 0..(N/2 - 1).
		_cos = new double[n / 2];
		_sin = new double[n / 2];
		for (int k = 0; k < n / 2; k++)
		{
			double angle = -2.0 * Math.PI * k / n;
			_cos[k] = Math.Cos(angle);
			_sin[k] = Math.Sin(angle);
		}
	}

	/// <summary>Computes the forward complex DFT in-place on <paramref name="re"/> and <paramref name="im"/>.</summary>
	public void Transform(double[] re, double[] im)
	{
		// Step 1: Bit-reversal swap.
		for (int i = 0; i < _n; i++)
		{
			int j = _bitRev[i];
			if (j <= i)
				continue;
			(re[i], re[j]) = (re[j], re[i]);
			(im[i], im[j]) = (im[j], im[i]);
		}

		// Step 2: Bottom-up butterfly passes doubling sub-DFT size from 2 up to N.
		for (int size = 2; size <= _n; size <<= 1)
		{
			int half = size >> 1;
			int step = _n / size;
			for (int i = 0; i < _n; i += size)
			{
				for (int k = 0; k < half; k++)
				{
					int tw = k * step;
					double wr = _cos[tw];
					double wi = _sin[tw];
					int u = i + k;
					int v = u + half;
					// Complex multiply twiddle * X[v], then butterfly combine with X[u].
					double tr = wr * re[v] - wi * im[v];
					double ti = wr * im[v] + wi * re[v];
					re[v] = re[u] - tr;
					im[v] = im[u] - ti;
					re[u] += tr;
					im[u] += ti;
				}
			}
		}
	}
}
