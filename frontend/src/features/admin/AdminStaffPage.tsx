import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Edit3, Lock, Plus, Unlock } from 'lucide-react';
import { toast } from 'sonner';
import { adminApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { ROLE_LABEL } from '@/lib/labels';
import type { Role, StaffAccount } from '@/types/api';
import { Badge, Button, Card, Field, Input, Modal, Select } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

const STAFF_ROLES: Role[] = ['WAITER', 'BARISTA', 'CASHIER', 'SHIFT_MANAGER'];

interface StaffForm {
  fullName: string;
  email: string;
  phone: string;
  role: Role;
  password: string;
  active: boolean;
}

export function AdminStaffPage() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin-staff'], queryFn: adminApi.staff });
  const [editing, setEditing] = useState<{ id: number | null; form: StaffForm } | null>(null);

  const saveMut = useMutation({
    mutationFn: ({ id, form }: { id: number | null; form: StaffForm }) =>
      id
        ? adminApi.updateStaff(id, {
            fullName: form.fullName,
            phone: form.phone || null,
            role: form.role,
            active: form.active,
          })
        : adminApi.createStaff({
            fullName: form.fullName,
            email: form.email,
            phone: form.phone || null,
            role: form.role,
            password: form.password,
          }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin-staff'] });
      setEditing(null);
      toast.success('Đã lưu tài khoản nhân viên');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const toggleActive = (s: StaffAccount) => {
    saveMut.mutate({
      id: s.id,
      form: {
        fullName: s.fullName,
        email: s.email,
        phone: s.phone ?? '',
        role: s.role,
        password: '',
        active: !s.active,
      },
    });
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-heading font-bold">Quản lý nhân viên</h1>
          <p className="text-sm text-roast">Tạo, chỉnh sửa hoặc khoá tài khoản 4 vai trò nhân viên.</p>
        </div>
        <Button
          size="sm"
          onClick={() =>
            setEditing({
              id: null,
              form: { fullName: '', email: '', phone: '', role: 'WAITER', password: '', active: true },
            })
          }
        >
          <Plus className="w-4 h-4" />Thêm nhân viên
        </Button>
      </div>

      <QueryBoundary q={q}>
        {(list) => (
          <Card className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-roast/5 text-roast text-xs uppercase">
                <tr>
                  <th className="p-3">Họ tên</th>
                  <th className="p-3">Email / SĐT</th>
                  <th className="p-3">Vai trò</th>
                  <th className="p-3">Trạng thái</th>
                  <th className="p-3 text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-roast/10">
                {list.map((s) => (
                  <tr key={s.id}>
                    <td className="p-3 font-medium">{s.fullName}</td>
                    <td className="p-3">
                      <div>{s.email}</div>
                      {s.phone && <div className="text-xs text-roast">{s.phone}</div>}
                    </td>
                    <td className="p-3"><Badge>{ROLE_LABEL[s.role]}</Badge></td>
                    <td className="p-3">
                      <Badge className={s.active ? 'bg-sage/20 text-sage' : 'bg-brick/15 text-brick'}>
                        {s.active ? 'Hoạt động' : 'Đã khoá'}
                      </Badge>
                    </td>
                    <td className="p-3 text-right whitespace-nowrap">
                      {s.role !== 'OWNER' && (
                        <>
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() =>
                              setEditing({
                                id: s.id,
                                form: {
                                  fullName: s.fullName,
                                  email: s.email,
                                  phone: s.phone ?? '',
                                  role: s.role,
                                  password: '',
                                  active: s.active,
                                },
                              })
                            }
                          >
                            <Edit3 className="w-4 h-4" />
                          </Button>
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => toggleActive(s)}
                            title={s.active ? 'Khoá tài khoản' : 'Mở khoá'}
                          >
                            {s.active ? <Lock className="w-4 h-4 text-brick" /> : <Unlock className="w-4 h-4 text-sage" />}
                          </Button>
                        </>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Card>
        )}
      </QueryBoundary>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa nhân viên' : 'Thêm nhân viên mới'}>
        {editing && (
          <form onSubmit={(e) => { e.preventDefault(); saveMut.mutate(editing); }} className="space-y-3">
            <Field label="Họ và tên">
              <Input value={editing.form.fullName} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, fullName: e.target.value } })} required />
            </Field>
            {!editing.id && (
              <Field label="Email đăng nhập">
                <Input type="email" value={editing.form.email} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, email: e.target.value } })} required />
              </Field>
            )}
            <Field label="Số điện thoại">
              <Input value={editing.form.phone} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, phone: e.target.value } })} />
            </Field>
            <Field label="Vai trò">
              <Select value={editing.form.role} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, role: e.target.value as Role } })}>
                {STAFF_ROLES.map((r) => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}
              </Select>
            </Field>
            {!editing.id && (
              <Field label="Mật khẩu ban đầu">
                <Input type="password" value={editing.form.password} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, password: e.target.value } })} required minLength={8} />
              </Field>
            )}
            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Huỷ</Button>
              <Button type="submit" loading={saveMut.isPending}>Lưu</Button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}

