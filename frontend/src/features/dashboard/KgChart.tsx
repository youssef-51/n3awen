import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';

export interface KgPoint {
  label: string;
  kg: number;
}

/**
 * Histogramme des kilos par période. Un graphique n'est pas lisible par un lecteur d'écran : le même contenu
 * est donné dans un tableau masqué visuellement (sr-only).
 */
export function KgChart({
  title,
  unit,
  columnLabel,
  points,
  locale,
}: {
  title: string;
  unit: string;
  columnLabel: string;
  points: KgPoint[];
  locale: string;
}) {
  const format = new Intl.NumberFormat(locale, { maximumFractionDigits: 1 });
  return (
    <figure className="space-y-2">
      <figcaption className="text-lg font-semibold">{title}</figcaption>
      <div aria-hidden="true" className="h-60 w-full">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={points} margin={{ top: 8, right: 8, bottom: 0, left: 0 }}>
            <CartesianGrid strokeDasharray="3 3" vertical={false} />
            <XAxis dataKey="label" tick={{ fontSize: 12 }} interval="preserveStartEnd" />
            <YAxis tick={{ fontSize: 12 }} width={40} allowDecimals={false} />
            <Tooltip
              formatter={(value) => [`${format.format(Number(value))} ${unit}`, columnLabel]}
            />
            <Bar dataKey="kg" fill="#15803d" radius={[4, 4, 0, 0]} isAnimationActive={false} />
          </BarChart>
        </ResponsiveContainer>
      </div>
      {/* sr-only sur un div, pas sur la table : une table sort de ses 1 px et fait déborder la page sur mobile */}
      <div className="sr-only">
        <table>
          <caption>{title}</caption>
          <thead>
            <tr>
              <th scope="col">{columnLabel}</th>
              <th scope="col">{unit}</th>
            </tr>
          </thead>
          <tbody>
            {points.map((p) => (
              <tr key={p.label}>
                <th scope="row">{p.label}</th>
                <td>{format.format(p.kg)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </figure>
  );
}
