import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { LogOut, MapPin, Plus, Star, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { authApi } from '@/api/endpoints';
import { errMsg } from '@/api/errors';
import { useAuthStore } from '@/store/authStore';
import { DIETARY, DIETARY_LABEL } from '@/lib/labels';
import type { Address, DietaryTag } from '@/types/api';
import { Badge, Button, Card, Empty, Field, Input, Modal, Tabs } from '@/components/ui/kit';
import { QueryBoundary } from '@/components/ui/QueryBoundary';

type Tab = 'info' | 'password' | 'addresses';

export function ProfilePage() {
  const [tab, setTab] = useState<Tab>('info');
  const user = useAuthStore((s) => s.user);
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const logout = useAuthStore((s) => s.logout);
  const nav = useNavigate();
  const isCustomer = user?.role === 'CUSTOMER';

  const handleLogout = async () => {
    try { await authApi.logout(refreshToken); } catch { /* ignore */ }
    logout();
    nav('/login');
  };

  return (
    <div className="max-w-2xl mx-auto space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-heading font-bold">Tài khoản</h1>
          <p className="text-sm text-roast">{user?.fullName} · {user?.email ?? user?.phone}</p>
        </div>
        <Button variant="secondary" size="sm" onClick={handleLogout}>
          <LogOut className="w-4 h-4" />Đăng xuất
        </Button>
      </div>

      <Tabs
        value={tab}
        onChange={setTab}
        tabs={[
          ...(isCustomer ? [{ id: 'info' as Tab, label: 'Thông tin cá nhân' }] : []),
          { id: 'password' as Tab, label: 'Đổi mật khẩu' },
          ...(isCustomer ? [{ id: 'addresses' as Tab, label: 'Địa chỉ' }] : []),
        ]}
      />

      {tab === 'info' && isCustomer && <ProfileInfoTab />}
      {tab === 'password' && <ChangePasswordTab />}
      {tab === 'addresses' && isCustomer && <AddressesTab />}
    </div>
  );
}

function ProfileInfoTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['me'], queryFn: authApi.me });
  const [fullName, setFullName] = useState('');
  const [phone, setPhone] = useState('');
  const [birthday, setBirthday] = useState('');
  const [prefs, setPrefs] = useState<DietaryTag[]>([]);

  useEffect(() => {
    if (q.data) {
      setFullName(q.data.fullName);
      setPhone(q.data.phone ?? '');
      setBirthday(q.data.birthday ?? '');
      setPrefs(q.data.dietaryPrefs ?? []);
    }
  }, [q.data]);

  const mut = useMutation({
    mutationFn: authApi.updateMe,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['me'] });
      toast.success('Đã cập nhật thông tin');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const togglePref = (t: DietaryTag) =>
    setPrefs((p) => (p.includes(t) ? p.filter((x) => x !== t) : [...p, t]));

  return (
    <QueryBoundary q={q}>
      {(me) => (
        <Card className="p-5 space-y-4">
          {me.tier && (
            <div className="flex items-center justify-between bg-caramel/10 rounded-xl p-3 text-sm">
              <span>Hạng thành viên: <b className="text-espresso">{me.tier}</b></span>
              <span className="tabular-nums font-semibold text-caramel">{me.points ?? 0} điểm</span>
            </div>
          )}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              mut.mutate({
                fullName: fullName.trim(),
                phone: phone.trim() || null,
                birthday: birthday || null,
                dietaryPrefs: prefs,
              });
            }}
            className="space-y-4"
          >
            <Field label="Họ và tên">
              <Input value={fullName} onChange={(e) => setFullName(e.target.value)} required />
            </Field>
            <Field label="Số điện thoại">
              <Input value={phone} onChange={(e) => setPhone(e.target.value)} />
            </Field>
            <Field label="Ngày sinh">
              <Input type="date" value={birthday} onChange={(e) => setBirthday(e.target.value)} />
            </Field>
            <div>
              <span className="text-sm font-medium text-roast block mb-2">Khẩu vị ưu tiên</span>
              <div className="flex flex-wrap gap-2">
                {DIETARY.map((t) => {
                  const active = prefs.includes(t);
                  return (
                    <button
                      key={t}
                      type="button"
                      onClick={() => togglePref(t)}
                      className={`px-3 py-1.5 rounded-full text-xs font-medium border ${active ? 'bg-caramel text-white border-caramel' : 'bg-white text-roast border-roast/20'}`}
                    >
                      {DIETARY_LABEL[t]}
                    </button>
                  );
                })}
              </div>
            </div>
            <Button type="submit" loading={mut.isPending}>Lưu thay đổi</Button>
          </form>
        </Card>
      )}
    </QueryBoundary>
  );
}

function ChangePasswordTab() {
  const [oldPassword, setOldPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const mut = useMutation({
    mutationFn: authApi.changePassword,
    onSuccess: () => {
      setOldPassword('');
      setNewPassword('');
      toast.success('Đã đổi mật khẩu');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <Card className="p-5">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          mut.mutate({ oldPassword, newPassword });
        }}
        className="space-y-4 max-w-md"
      >
        <Field label="Mật khẩu hiện tại">
          <Input type="password" value={oldPassword} onChange={(e) => setOldPassword(e.target.value)} required />
        </Field>
        <Field label="Mật khẩu mới" hint="Tối thiểu 8 ký tự, gồm chữ và số">
          <Input type="password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} required minLength={8} />
        </Field>
        <Button type="submit" loading={mut.isPending}>Cập nhật mật khẩu</Button>
      </form>
    </Card>
  );
}

const emptyAddr = (): Omit<Address, 'id'> => ({
  label: 'Nhà riêng',
  recipient: '',
  phone: '',
  line1: '',
  ward: '',
  district: '',
  city: 'TP. Hồ Chí Minh',
  lat: 10.7769,
  lng: 106.7009,
  isDefault: false,
});

function AddressesTab() {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['addresses'], queryFn: authApi.addresses });
  const [editing, setEditing] = useState<{ id: number | null; form: Omit<Address, 'id'> } | null>(null);

  const saveMut = useMutation({
    mutationFn: ({ id, form }: { id: number | null; form: Omit<Address, 'id'> }) =>
      id ? authApi.updateAddress(id, form) : authApi.createAddress(form),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['addresses'] });
      setEditing(null);
      toast.success('Đã lưu địa chỉ');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const delMut = useMutation({
    mutationFn: authApi.deleteAddress,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['addresses'] });
      toast.success('Đã xoá địa chỉ');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  const defMut = useMutation({
    mutationFn: authApi.setDefaultAddress,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['addresses'] });
      toast.success('Đã đặt làm mặc định');
    },
    onError: (e) => toast.error(errMsg(e)),
  });

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button size="sm" onClick={() => setEditing({ id: null, form: emptyAddr() })}>
          <Plus className="w-4 h-4" />Thêm địa chỉ
        </Button>
      </div>

      <QueryBoundary q={q}>
        {(list) =>
          list.length === 0 ? (
            <Empty title="Chưa có địa chỉ nào" hint="Thêm địa chỉ để tiện cho các đơn giao hàng sau này." />
          ) : (
            <div className="space-y-3">
              {list.map((a) => (
                <Card key={a.id} className="p-4 flex items-start justify-between gap-3">
                  <div className="space-y-1 text-sm">
                    <div className="flex items-center gap-2">
                      <MapPin className="w-4 h-4 text-caramel" />
                      <span className="font-semibold">{a.label}</span>
                      {a.isDefault && <Badge className="bg-sage/20 text-sage">Mặc định</Badge>}
                    </div>
                    <p className="text-espresso">{a.recipient} · {a.phone}</p>
                    <p className="text-roast">{a.line1}, {a.ward}, {a.district}, {a.city}</p>
                  </div>
                  <div className="flex items-center gap-1 shrink-0">
                    {!a.isDefault && (
                      <Button variant="ghost" size="sm" onClick={() => defMut.mutate(a.id)} title="Đặt mặc định">
                        <Star className="w-4 h-4" />
                      </Button>
                    )}
                    <Button variant="secondary" size="sm" onClick={() => setEditing({ id: a.id, form: { ...a } })}>Sửa</Button>
                    <Button variant="ghost" size="sm" onClick={() => delMut.mutate(a.id)}>
                      <Trash2 className="w-4 h-4 text-brick" />
                    </Button>
                  </div>
                </Card>
              ))}
            </div>
          )
        }
      </QueryBoundary>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing?.id ? 'Sửa địa chỉ' : 'Thêm địa chỉ mới'}>
        {editing && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              saveMut.mutate(editing);
            }}
            className="space-y-3"
          >
            <Field label="Nhãn (Nhà, Công ty…)">
              <Input value={editing.form.label} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, label: e.target.value } })} required />
            </Field>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Người nhận">
                <Input value={editing.form.recipient} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, recipient: e.target.value } })} required />
              </Field>
              <Field label="SĐT">
                <Input value={editing.form.phone} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, phone: e.target.value } })} required />
              </Field>
            </div>
            <Field label="Số nhà, đường">
              <Input value={editing.form.line1} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, line1: e.target.value } })} required />
            </Field>
            <div className="grid grid-cols-3 gap-2">
              <Field label="Phường/Xã">
                <Input value={editing.form.ward} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, ward: e.target.value } })} required />
              </Field>
              <Field label="Quận/Huyện">
                <Input value={editing.form.district} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, district: e.target.value } })} required />
              </Field>
              <Field label="Tỉnh/TP">
                <Input value={editing.form.city} onChange={(e) => setEditing({ ...editing, form: { ...editing.form, city: e.target.value } })} required />
              </Field>
            </div>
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

