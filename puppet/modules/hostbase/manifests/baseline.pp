# Base packages, deployment directories and log locations.
class hostbase::baseline {

  # The host is new on every provision, so always refresh the index once.
  exec { 'apt-update':
    command => '/usr/bin/apt-get update -y',
    creates => '/var/lib/puppet-apt-updated',
  }

  exec { 'mark-apt-updated':
    command => '/usr/bin/touch /var/lib/puppet-apt-updated',
    creates => '/var/lib/puppet-apt-updated',
    require => Exec['apt-update'],
  }

  $base_packages = [
    'ca-certificates',
    'curl',
    'gnupg',
    'jq',
    'unzip',
    'python3',
    'unattended-upgrades',
  ]

  package { $base_packages:
    ensure  => installed,
    require => Exec['apt-update'],
  }

  file { '/opt/expense-app':
    ensure => directory,
    owner  => 'root',
    group  => 'root',
    mode   => '0750',
  }

  file { '/opt/expense-app/config':
    ensure  => directory,
    owner   => 'root',
    group   => 'root',
    mode    => '0750',
    require => File['/opt/expense-app'],
  }

  file { '/var/log/expense-app':
    ensure => directory,
    owner  => 'root',
    group  => 'adm',
    mode   => '0750',
  }
}
