import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Lock, Save } from 'lucide-react';
import { toast } from 'sonner';
import { adminApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { ROLE_LABEL } from '@/lib/labels';
import type { Permission, Role } from '@/types/api';
import { Button, Card } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

const MATRIX_ROLES: Role[] = ['WAITER', 'BARISTA', 'CASHIER', 'SHIFT_MANAGER', 'OWNER'];

export function AdminRolesPage() {
  const qc = useQueryClient();
  const permsQ = useQuery({ queryKey: ['admin-permissions'], queryFn: adminApi.permissions });
  const rolesQ = useQuery({ queryKey: ['admin-roles'], queryFn: adminApi.roles });

  const [draft, setDraft] = useState<Record<Role, Permission[]>>({} as Record<Role, Permission[]>);

  useEffect(() => {
    if (rolesQ.data) {
      const m = {} as Record<Role, Permission[]>;
      for (const r of rolesQ.data) m[r.role] = [...r.permissions];
      setDraft(m);
    }
  }, [rolesQ.data]);

  const saveMut = useMutation({
    mutationFn: ({ role, permissions }: { role: Role; permissions: Permission[] }) =>
      adminApi.setRole(role, permissions),
    onSuccess: (res) => {
      qc.invalidateQueries({ queryKey: ['admin-roles'] });
      toast.success(`Đã lưu quyền cho ${ROLE_LABEL[res.role]}`);
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const toggle = (role: Role, perm: Permission) => {
    if (role === 'OWNER') return;
    setDraft((cur) => {
      const list = cur[role] ?? [];
      return {
        ...cur,
        [role]: list.includes(perm) ? list.filter((p) => p !== perm) : [...list, perm],
      };
    });
  };

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-heading font-bold">Ma trận phân quyền</h1>
        <p className="text-sm text-roast">
          Thay đổi có hiệu lực ở lần refresh token kế tiếp của nhân viên. Cột Chủ quán (OWNER) luôn khoá.
        </p>
      </div>

      <QueryBoundary q={permsQ}>
        {(perms) => (
          <QueryBoundary q={rolesQ}>
            {() => (
              <Card className="overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-roast/5 text-roast text-xs uppercase">
                    <tr>
                      <th className="p-3 min-w-[220px]">Quyền</th>
                      {MATRIX_ROLES.map((r) => (
                        <th key={r} className="p-3 text-center whitespace-nowrap">
                          <div className="flex flex-col items-center gap-1.5">
                            <span className="inline-flex items-center gap-1">
                              {ROLE_LABEL[r]}
                              {r === 'OWNER' && <Lock className="w-3.5 h-3.5 text-roast/60" />}
                            </span>
                            {r !== 'OWNER' && (
                              <Button
                                size="sm"
                                variant="secondary"
                                loading={saveMut.isPending}
                                onClick={() => saveMut.mutate({ role: r, permissions: draft[r] ?? [] })}
                              >
                                <Save className="w-3.5 h-3.5" />Lưu
                              </Button>
                            )}
                          </div>
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-roast/10">
                    {perms.map((p) => (
                      <tr key={p.code} className="hover:bg-caramel/5">
                        <td className="p-3">
                          <div className="font-mono text-xs font-semibold text-espresso">{p.code}</div>
                          <div className="text-xs text-roast">{p.description}</div>
                        </td>
                        {MATRIX_ROLES.map((r) => {
                          const checked = (draft[r] ?? []).includes(p.code);
                          const locked = r === 'OWNER';
                          return (
                            <td key={r} className="p-3 text-center">
                              <input
                                type="checkbox"
                                checked={checked}
                                disabled={locked}
                                onChange={() => toggle(r, p.code)}
                                className="w-4 h-4 accent-caramel cursor-pointer disabled:opacity-50"
                                aria-label={`${ROLE_LABEL[r]} - ${p.code}`}
                              />
                            </td>
                          );
                        })}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </Card>
            )}
          </QueryBoundary>
        )}
      </QueryBoundary>
    </div>
  );
}

