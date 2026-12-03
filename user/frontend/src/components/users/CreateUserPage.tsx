import { useApp } from '../../context/AppContext'
import { useToast } from '../../context/ToastContext'
import { PageHeader } from '../ui/PageHeader'
import { UserForm } from './UserForm'

export function CreateUserPage({ onViewDirectory }: { onViewDirectory: () => void }) {
  const { createUser, getRole } = useApp()
  const toast = useToast()

  return (
    <>
      <PageHeader
        title="Create New User"
        description="Provision an account and assign a role. Permissions are inherited from the role matrix."
        actions={
          <button type="button" className="btn-secondary" onClick={onViewDirectory}>
            View directory
          </button>
        }
      />
      <UserForm
        onSubmit={createUser}
        onSaved={(input) =>
          toast.success('User created successfully', `${input.firstName} ${input.lastName} was added as ${getRole(input.roleId)?.name ?? 'a new user'}.`)
        }
      />
    </>
  )
}
