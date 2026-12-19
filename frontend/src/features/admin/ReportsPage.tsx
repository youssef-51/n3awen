import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  changeDonationVisibility,
  decideReport,
  listReports,
  type AdminReport,
  type ReportStatus,
} from '../../shared/api/admin';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';

const STATUSES: ReportStatus[] = ['OPEN', 'ACCEPTED', 'REJECTED'];

/** Écran « Signalements » (US-28) : traiter la file, masquer, rétablir ou supprimer un don. */
export default function ReportsPage() {
  const { t } = useTranslation();
  const [status, setStatus] = useState<ReportStatus>('OPEN');
  const [page, setPage] = useState(0);

  const { data, isLoading } = useQuery({
    queryKey: ['admin', 'reports', status, page],
    queryFn: () => listReports({ status, page }),
  });

  const items = data?.content ?? [];
  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="mx-auto max-w-2xl space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t('admin.reports.title')}</h1>
      <p className="text-base text-gray-600">{t('admin.reports.help')}</p>

      <label className="block text-base font-medium">
        {t('admin.reports.filterStatus')}
        <select
          value={status}
          onChange={(e) => {
            setStatus(e.target.value as ReportStatus);
            setPage(0);
          }}
          className="mt-1 w-full rounded-lg border border-gray-300 p-2 text-base"
        >
          {STATUSES.map((v) => (
            <option key={v} value={v}>
              {t(`admin.reports.status.${v}`)}
            </option>
          ))}
        </select>
      </label>

      {!isLoading && items.length === 0 && <p className="text-base">{t('admin.reports.empty')}</p>}
      {items.map((r) => (
        <ReportCard key={r.id} report={r} />
      ))}

      {totalPages > 1 && (
        <div className="flex items-center justify-between gap-2">
          <Button variant="outline" onClick={() => setPage((p) => p - 1)} disabled={page === 0}>
            {t('admin.users.previous')}
          </Button>
          <span className="text-base text-gray-600">
            {t('admin.users.pageOf', { page: page + 1, total: totalPages })}
          </span>
          <Button
            variant="outline"
            onClick={() => setPage((p) => p + 1)}
            disabled={page + 1 >= totalPages}
          >
            {t('admin.users.next')}
          </Button>
        </div>
      )}
    </section>
  );
}

function ReportCard({ report: r }: { report: AdminReport }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<'HIDE' | 'DELETE' | null>(null);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);

  function fail(e: unknown) {
    const code = apiErrorCode(e);
    // 409 : le signalement ou le don a changé entre-temps, la liste n'est plus à jour
    setError(
      code === 'INVALID_STATUS_TRANSITION'
        ? t('admin.reports.conflict')
        : (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
    );
    void queryClient.invalidateQueries({ queryKey: ['admin', 'reports'] });
  }

  const decision = useMutation({
    mutationFn: (d: 'ACCEPTED' | 'REJECTED') => decideReport(r.id!, d),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin', 'reports'] }),
    onError: fail,
  });

  const visibility = useMutation({
    mutationFn: (change: { hidden: boolean; delete?: boolean; reason?: string }) =>
      changeDonationVisibility(r.donationId!, change),
    onSuccess: () => {
      setPending(null);
      setReason('');
      return queryClient.invalidateQueries({ queryKey: ['admin', 'reports'] });
    },
    onError: fail,
  });

  const donationStatus = r.donationStatus;
  const canHide = donationStatus === 'AVAILABLE';
  const canRestore = donationStatus === 'HIDDEN';
  const canDelete = donationStatus === 'AVAILABLE' || donationStatus === 'HIDDEN';

  function confirm() {
    if (!pending) return;
    if (!reason.trim()) {
      setError(t('errors.required'));
      return;
    }
    setError(null);
    visibility.mutate({ hidden: true, delete: pending === 'DELETE', reason: reason.trim() });
  }

  return (
    <article className="space-y-2 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
      <div className="flex items-start justify-between gap-2">
        <h2 className="text-lg font-semibold">{r.donationTitle}</h2>
        <span className="rounded-full bg-gray-100 px-3 py-1 text-sm font-medium">
          {t(`admin.reports.donationStatus.${donationStatus}`)}
        </span>
      </div>
      <p className="text-base font-medium">
        {t(`report.reasons.${r.reason}`, { defaultValue: r.reason })}
      </p>
      {r.comment && <p className="text-base text-gray-700">{r.comment}</p>}
      <p className="text-base text-gray-600">
        {t('admin.reports.by', {
          name: r.reporterName,
          type: t(`admin.users.type.${r.reporterType}`),
        })}
      </p>

      {r.status === 'OPEN' && !pending && (
        <div className="grid grid-cols-2 gap-2">
          <Button onClick={() => decision.mutate('ACCEPTED')} disabled={decision.isPending}>
            {t('admin.reports.accept')}
          </Button>
          <Button
            variant="outline"
            onClick={() => decision.mutate('REJECTED')}
            disabled={decision.isPending}
          >
            {t('admin.reports.rejectReport')}
          </Button>
        </div>
      )}

      {!pending && (canHide || canRestore || canDelete) && (
        <div className="grid grid-cols-2 gap-2">
          {canHide && (
            <Button
              variant="outline"
              onClick={() => {
                setError(null);
                setPending('HIDE');
              }}
            >
              {t('admin.reports.hide')}
            </Button>
          )}
          {canRestore && (
            <Button
              variant="outline"
              onClick={() => visibility.mutate({ hidden: false })}
              disabled={visibility.isPending}
            >
              {t('admin.reports.restore')}
            </Button>
          )}
          {canDelete && (
            <Button
              variant="outline"
              onClick={() => {
                setError(null);
                setPending('DELETE');
              }}
            >
              {t('admin.reports.delete')}
            </Button>
          )}
        </div>
      )}

      {pending && (
        <div className="space-y-2">
          <label htmlFor={`reason-${r.id}`} className="block text-base font-medium">
            {pending === 'DELETE' ? t('admin.reports.reasonDelete') : t('admin.reports.reasonHide')}
          </label>
          <textarea
            id={`reason-${r.id}`}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            className="min-h-24 w-full rounded-lg border border-gray-300 p-3 text-base"
          />
          <div className="grid grid-cols-2 gap-2">
            <Button onClick={confirm} disabled={visibility.isPending}>
              {t('admin.confirm')}
            </Button>
            <Button
              variant="outline"
              onClick={() => {
                setPending(null);
                setError(null);
              }}
            >
              {t('admin.cancel')}
            </Button>
          </div>
        </div>
      )}

      {error && (
        <p role="alert" className="text-base text-red-600">
          {error}
        </p>
      )}
    </article>
  );
}
